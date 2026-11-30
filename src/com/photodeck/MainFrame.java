package com.photodeck;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;

/** Main window: thumbnail grid, full image viewer, slideshow, search and favourites. */
public class MainFrame extends JFrame {
    public static final String APP_NAME = "PhotoDeck";
    private static final int THUMB = 128;
    private static final int CELL_W = 156;
    private static final int CELL_H = 168;

    private final Settings settings = new Settings();
    private final FavoritesManager favorites = new FavoritesManager();

    private final List<ImageEntry> allImages = new ArrayList<>();
    private final DefaultListModel<ImageEntry> model = new DefaultListModel<>();
    private File currentFolder;

    // thumbnails are decoded on background threads; the cache is limited to 600 entries
    private final Map<File, BufferedImage> thumbCache = Collections.synchronizedMap(
            new LinkedHashMap<File, BufferedImage>(256, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<File, BufferedImage> e) {
                    return size() > 600;
                }
            });
    private final Set<File> inFlight = ConcurrentHashMap.newKeySet();
    private final Set<File> failed = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "thumb-loader");
        t.setDaemon(true);
        return t;
    });

    private final JList<ImageEntry> thumbList = new JList<>(model);
    private final JTextField searchField = new JTextField(18);
    private final JToggleButton favOnly = new JToggleButton("Favorites only");
    private final CardLayout cards = new CardLayout();
    private final JPanel center = new JPanel(cards);
    private final ViewerPanel viewer = new ViewerPanel();
    private final JToolBar mainBar = new JToolBar();
    private final JToolBar viewerBar = new JToolBar();
    private final JLabel status = new JLabel(" ");
    private final JButton favBtn = new JButton("Add to favorites");
    private final JButton playBtn = new JButton("Play slideshow");
    private final JSpinner intervalSpin;
    private final javax.swing.Timer slideTimer;

    private boolean viewerShowing;
    private boolean fullscreen;
    private int currentIndex = -1;
    private int loadToken;
    private Rectangle normalBounds;

    public MainFrame() {
        super(APP_NAME);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setIconImages(List.of(Logo.render(16), Logo.render(32), Logo.render(64), Logo.render(128)));
        setSize(1100, 720);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);

        intervalSpin = new JSpinner(new SpinnerNumberModel(settings.getSlideSeconds(), 1, 60, 1));
        slideTimer = new javax.swing.Timer(settings.getSlideSeconds() * 1000, e -> step(1));

        buildMainBar();
        buildViewerBar();
        buildThumbList();

        JPanel viewerCard = new JPanel(new BorderLayout());
        viewerCard.add(viewerBar, BorderLayout.NORTH);
        viewerCard.add(viewer, BorderLayout.CENTER);
        center.add(new JScrollPane(thumbList), "grid");
        center.add(viewerCard, "viewer");

        status.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(mainBar, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        viewer.setOnChange(this::updateViewerStatus);
        viewer.setOnDoubleClick(this::toggleFullscreen);
        bindKeys();

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { onFilterChanged(); }
            @Override public void removeUpdate(DocumentEvent e) { onFilterChanged(); }
            @Override public void changedUpdate(DocumentEvent e) { onFilterChanged(); }
        });
        favOnly.addActionListener(e -> onFilterChanged());
        intervalSpin.addChangeListener(e -> {
            int s = (Integer) intervalSpin.getValue();
            slideTimer.setDelay(s * 1000);
            settings.setSlideSeconds(s);
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                slideTimer.stop();
                pool.shutdownNow();
                dispose();
                System.exit(0);
            }
        });
        updateStatus();
    }

    // ------------------------------------------------------------------ UI construction

    private void buildMainBar() {
        mainBar.setFloatable(false);
        JButton open = new JButton("Open folder...");
        open.addActionListener(e -> chooseFolder());
        mainBar.add(open);
        mainBar.addSeparator();
        mainBar.add(new JLabel(" Search: "));
        searchField.setMaximumSize(searchField.getPreferredSize());
        mainBar.add(searchField);
        mainBar.add(Box.createHorizontalStrut(8));
        mainBar.add(favOnly);
        mainBar.add(Box.createHorizontalGlue());
        JButton about = new JButton("About");
        about.addActionListener(e -> JOptionPane.showMessageDialog(this,
                APP_NAME + " 1.0\nA desktop image viewer and slideshow built with Java Swing.\n\n"
                        + "Shortcuts (viewer): Left/Right = prev/next, + / - = zoom, 0 = fit, 1 = 100%,\n"
                        + "R / L = rotate, F = favorite, Space = slideshow, F11 = full screen, Esc = back",
                "About " + APP_NAME, JOptionPane.INFORMATION_MESSAGE, new ImageIcon(Logo.render(64))));
        mainBar.add(about);
    }

    private void buildViewerBar() {
        viewerBar.setFloatable(false);
        addBtn("< Back to grid", e -> showGrid());
        viewerBar.addSeparator();
        addBtn("< Prev", e -> step(-1));
        addBtn("Next >", e -> step(1));
        viewerBar.addSeparator();
        addBtn("Zoom -", e -> viewer.zoomBy(1 / 1.25, null));
        addBtn("Zoom +", e -> viewer.zoomBy(1.25, null));
        addBtn("Fit", e -> viewer.fitToWindow());
        addBtn("100%", e -> viewer.actualSize());
        viewerBar.addSeparator();
        addBtn("Rotate L", e -> viewer.rotate(-90));
        addBtn("Rotate R", e -> viewer.rotate(90));
        viewerBar.addSeparator();
        favBtn.addActionListener(e -> toggleFavoriteCurrent());
        viewerBar.add(favBtn);
        viewerBar.addSeparator();
        playBtn.addActionListener(e -> toggleSlideshow());
        viewerBar.add(playBtn);
        viewerBar.add(new JLabel(" every "));
        intervalSpin.setMaximumSize(new Dimension(60, 28));
        viewerBar.add(intervalSpin);
        viewerBar.add(new JLabel(" s "));
        viewerBar.addSeparator();
        addBtn("Full screen", e -> toggleFullscreen());
    }

    private void addBtn(String text, java.awt.event.ActionListener l) {
        JButton b = new JButton(text);
        b.setFocusable(false);
        b.addActionListener(l);
        viewerBar.add(b);
    }

    private void buildThumbList() {
        thumbList.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        thumbList.setVisibleRowCount(-1);
        thumbList.setFixedCellWidth(CELL_W);
        thumbList.setFixedCellHeight(CELL_H);
        thumbList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        thumbList.setCellRenderer(new ThumbCell());
        thumbList.setToolTipText("");
        thumbList.setBackground(Color.WHITE);

        JPopupMenu popup = new JPopupMenu();
        JMenuItem openItem = new JMenuItem("Open");
        openItem.addActionListener(e -> { int i = thumbList.getSelectedIndex(); if (i >= 0) openViewer(i); });
        JMenuItem favItem = new JMenuItem("Toggle favorite");
        favItem.addActionListener(e -> {
            ImageEntry en = thumbList.getSelectedValue();
            if (en != null) toggleFavorite(en);
        });
        JMenuItem revealItem = new JMenuItem("Show in folder");
        revealItem.addActionListener(e -> {
            ImageEntry en = thumbList.getSelectedValue();
            if (en == null) return;
            try {
                Desktop.getDesktop().open(en.getFile().getParentFile());
            } catch (Exception ex) {
                showError("Could not open the folder", ex);
            }
        });
        popup.add(openItem);
        popup.add(favItem);
        popup.add(revealItem);

        thumbList.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int i = cellAt(e);
                    if (i >= 0) openViewer(i);
                }
            }
            @Override public void mousePressed(MouseEvent e) { maybePopup(e); }
            @Override public void mouseReleased(MouseEvent e) { maybePopup(e); }
            private void maybePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int i = cellAt(e);
                if (i >= 0) {
                    thumbList.setSelectedIndex(i);
                    popup.show(thumbList, e.getX(), e.getY());
                }
            }
        });
    }

    private int cellAt(MouseEvent e) {
        int i = thumbList.locationToIndex(e.getPoint());
        if (i < 0) return -1;
        Rectangle r = thumbList.getCellBounds(i, i);
        return r != null && r.contains(e.getPoint()) ? i : -1;
    }

    private void bindKeys() {
        key("LEFT", () -> step(-1));
        key("RIGHT", () -> step(1));
        key("PAGE_UP", () -> step(-1));
        key("PAGE_DOWN", () -> step(1));
        key("EQUALS", () -> viewer.zoomBy(1.25, null));
        key("ADD", () -> viewer.zoomBy(1.25, null));
        key("MINUS", () -> viewer.zoomBy(1 / 1.25, null));
        key("SUBTRACT", () -> viewer.zoomBy(1 / 1.25, null));
        key("0", viewer::fitToWindow);
        key("1", viewer::actualSize);
        key("R", () -> viewer.rotate(90));
        key("L", () -> viewer.rotate(-90));
        key("F", this::toggleFavoriteCurrent);
        key("SPACE", this::toggleSlideshow);
        key("ESCAPE", this::onEscape);
        key("F11", this::toggleFullscreen);
        key("F5", () -> { startSlideshow(); if (viewerShowing && !fullscreen) toggleFullscreen(); });
        key("ENTER", () -> {
            if (!viewerShowing && thumbList.getSelectedIndex() >= 0) openViewer(thumbList.getSelectedIndex());
        });
    }

    private void key(String stroke, Runnable action) {
        String name = "act-" + stroke;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(stroke), name);
        getRootPane().getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                boolean typing = owner instanceof JTextComponent;
                boolean always = stroke.equals("ESCAPE") || stroke.equals("F11") || stroke.equals("F5");
                if (always || (viewerShowing && !typing) || (stroke.equals("ENTER") && !typing)) action.run();
            }
        });
    }

    // ------------------------------------------------------------------ folder handling

    public void openLastFolder() {
        File last = settings.getLastFolder();
        if (last != null) loadFolder(last);
    }

    private void chooseFolder() {
        JFileChooser fc = new JFileChooser(currentFolder != null ? currentFolder : settings.getLastFolder());
        fc.setDialogTitle("Choose a folder with images");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) loadFolder(fc.getSelectedFile());
    }

    public void loadFolder(File dir) {
        if (dir == null || !dir.isDirectory()) {
            JOptionPane.showMessageDialog(this, "That folder does not exist.", APP_NAME, JOptionPane.WARNING_MESSAGE);
            return;
        }
        showGrid();
        status.setText("Scanning " + dir.getName() + " ...");
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        new SwingWorker<List<ImageEntry>, Void>() {
            @Override protected List<ImageEntry> doInBackground() throws Exception {
                try (Stream<Path> s = Files.list(dir.toPath())) {
                    return s.map(Path::toFile).filter(ImageUtil::isImage).map(ImageEntry::new)
                            .sorted().collect(Collectors.toList());
                }
            }
            @Override protected void done() {
                setCursor(java.awt.Cursor.getDefaultCursor());
                try {
                    List<ImageEntry> list = get();
                    currentFolder = dir;
                    allImages.clear();
                    allImages.addAll(list);
                    thumbCache.clear();
                    failed.clear();
                    settings.setLastFolder(dir);
                    setTitle(dir.getName() + " - " + APP_NAME);
                    applyFilter();
                    if (list.isEmpty()) {
                        JOptionPane.showMessageDialog(MainFrame.this,
                                "No supported images (JPG, PNG, GIF, BMP) found in this folder.",
                                APP_NAME, JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    showError("Could not read the folder", ex);
                    updateStatus();
                }
            }
        }.execute();
    }

    private void onFilterChanged() {
        if (viewerShowing) showGrid();
        applyFilter();
    }

    private void applyFilter() {
        String q = searchField.getText().trim().toLowerCase(Locale.ROOT);
        boolean onlyFav = favOnly.isSelected();
        List<ImageEntry> shown = new ArrayList<>();
        for (ImageEntry e : allImages) {
            if (!q.isEmpty() && !e.getName().toLowerCase(Locale.ROOT).contains(q)) continue;
            if (onlyFav && !favorites.isFavorite(e.getFile())) continue;
            shown.add(e);
        }
        model.clear();
        model.addAll(shown);
        updateStatus();
    }

    private void updateStatus() {
        if (viewerShowing) { updateViewerStatus(); return; }
        if (currentFolder == null) {
            status.setText("Click \"Open folder...\" to start.");
            return;
        }
        status.setText(String.format("%s   |   %d shown of %d images   |   %d favorites",
                currentFolder.getAbsolutePath(), model.size(), allImages.size(), favorites.count()));
    }

    // ------------------------------------------------------------------ thumbnails

    private void requestThumb(File f) {
        if (!inFlight.add(f)) return;
        pool.submit(() -> {
            try {
                thumbCache.put(f, ImageUtil.readThumbnail(f, THUMB));
            } catch (Exception | OutOfMemoryError e) {
                failed.add(f);
            } finally {
                inFlight.remove(f);
            }
            SwingUtilities.invokeLater(thumbList::repaint);
        });
    }

    private class ThumbCell extends JComponent implements ListCellRenderer<ImageEntry> {
        private ImageEntry entry;
        private boolean selected, fav, bad;
        private BufferedImage thumb;

        @Override
        public Component getListCellRendererComponent(JList<? extends ImageEntry> list, ImageEntry value,
                int index, boolean isSelected, boolean cellHasFocus) {
            entry = value;
            selected = isSelected;
            thumb = thumbCache.get(value.getFile());
            bad = failed.contains(value.getFile());
            fav = favorites.isFavorite(value.getFile());
            if (thumb == null && !bad) requestThumb(value.getFile());
            return this;
        }

        @Override public Dimension getPreferredSize() { return new Dimension(CELL_W, CELL_H); }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(selected ? new Color(0xD6E4FF) : new Color(0xF4F4F8));
            g.fillRoundRect(4, 4, getWidth() - 8, getHeight() - 8, 12, 12);
            if (selected) {
                g.setColor(new Color(0x4C6EF5));
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(4, 4, getWidth() - 9, getHeight() - 9, 12, 12);
            }
            int areaX = (getWidth() - THUMB) / 2;
            if (thumb != null) {
                g.drawImage(thumb, areaX + (THUMB - thumb.getWidth()) / 2, 14 + (THUMB - thumb.getHeight()) / 2, null);
            } else {
                g.setColor(new Color(0xDDDDE3));
                g.fillRoundRect(areaX + 8, 22, THUMB - 16, THUMB - 16, 8, 8);
                g.setColor(new Color(0x888899));
                g.drawString(bad ? "Unreadable" : "Loading...", areaX + 34, 14 + THUMB / 2);
            }
            g.setColor(new Color(0x222222));
            g.setFont(getFont().deriveFont(Font.PLAIN, 12f));
            FontMetrics fm = g.getFontMetrics();
            String name = entry.getName();
            int max = CELL_W - 20;
            while (fm.stringWidth(name) > max && name.length() > 4) name = name.substring(0, name.length() - 4) + "...";
            g.drawString(name, (getWidth() - fm.stringWidth(name)) / 2, CELL_H - 16);
            if (fav) drawStar(g, getWidth() - 20, 20, 9);
            g.dispose();
        }
    }

    private static void drawStar(Graphics2D g, double cx, double cy, double r) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            double rad = (i % 2 == 0) ? r : r * 0.45;
            double x = cx + Math.cos(ang) * rad, y = cy + Math.sin(ang) * rad;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.closePath();
        g.setColor(new Color(0xFFC107));
        g.fill(p);
        g.setColor(new Color(0xB38600));
        g.setStroke(new BasicStroke(1f));
        g.draw(p);
    }

    // ------------------------------------------------------------------ viewer

    private ImageEntry currentEntry() {
        return currentIndex >= 0 && currentIndex < model.size() ? model.get(currentIndex) : null;
    }

    private void openViewer(int index) {
        if (model.isEmpty()) return;
        viewerShowing = true;
        cards.show(center, "viewer");
        showIndex(index);
        viewer.requestFocusInWindow();
    }

    private void showGrid() {
        stopSlideshow();
        if (fullscreen) toggleFullscreen();
        ImageEntry cur = viewerShowing ? currentEntry() : null;
        viewerShowing = false;
        loadToken++;
        cards.show(center, "grid");
        if (favOnly.isSelected() && cur != null) applyFilter();
        if (cur != null) {
            int i = model.indexOf(cur);
            if (i >= 0) {
                thumbList.setSelectedIndex(i);
                thumbList.ensureIndexIsVisible(i);
            }
        }
        thumbList.repaint();
        thumbList.requestFocusInWindow();
        updateStatus();
    }

    private void step(int delta) {
        if (viewerShowing && !model.isEmpty()) showIndex(currentIndex + delta);
    }

    private void showIndex(int idx) {
        int n = model.size();
        if (n == 0) return;
        currentIndex = ((idx % n) + n) % n;
        ImageEntry entry = model.get(currentIndex);
        int token = ++loadToken;
        refreshFavButton();
        new SwingWorker<BufferedImage, Void>() {
            @Override protected BufferedImage doInBackground() throws Exception {
                return ImageUtil.readFull(entry.getFile());
            }
            @Override protected void done() {
                if (token != loadToken) return;   // user already moved on
                try {
                    viewer.setImage(get());
                } catch (Exception ex) {
                    viewer.setMessage("Cannot open " + entry.getName() + ": " + rootMessage(ex));
                }
            }
        }.execute();
        updateViewerStatus();
    }

    private void updateViewerStatus() {
        ImageEntry e = currentEntry();
        if (!viewerShowing || e == null) return;
        String dims = viewer.hasImage() ? viewer.getImageWidth() + " x " + viewer.getImageHeight() + "   |   " : "";
        status.setText(String.format("%s   |   %d / %d   |   %s%s   |   Zoom %d%%",
                e.getName(), currentIndex + 1, model.size(), dims, ImageUtil.humanSize(e.getSize()),
                viewer.getZoomPercent()));
    }

    // ------------------------------------------------------------------ favourites

    private void toggleFavoriteCurrent() {
        ImageEntry e = currentEntry();
        if (viewerShowing && e != null) toggleFavorite(e);
    }

    private void toggleFavorite(ImageEntry e) {
        favorites.toggle(e.getFile());
        if (favorites.getLastError() != null) {
            JOptionPane.showMessageDialog(this, favorites.getLastError(), APP_NAME, JOptionPane.WARNING_MESSAGE);
        }
        refreshFavButton();
        if (!viewerShowing && favOnly.isSelected()) applyFilter();
        thumbList.repaint();
        updateStatus();
    }

    private void refreshFavButton() {
        ImageEntry e = currentEntry();
        favBtn.setText(e != null && favorites.isFavorite(e.getFile()) ? "Remove favorite" : "Add to favorites");
    }

    // ------------------------------------------------------------------ slideshow & full screen

    private void toggleSlideshow() {
        if (slideTimer.isRunning()) stopSlideshow(); else startSlideshow();
    }

    private void startSlideshow() {
        if (model.size() < 2) {
            JOptionPane.showMessageDialog(this, "Open a folder with at least two images to run a slideshow.",
                    APP_NAME, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (!viewerShowing) openViewer(Math.max(0, thumbList.getSelectedIndex()));
        slideTimer.setDelay((Integer) intervalSpin.getValue() * 1000);
        slideTimer.restart();
        playBtn.setText("Pause slideshow");
    }

    private void stopSlideshow() {
        slideTimer.stop();
        playBtn.setText("Play slideshow");
    }

    private void onEscape() {
        if (fullscreen) toggleFullscreen();
        else if (slideTimer.isRunning()) stopSlideshow();
        else if (viewerShowing) showGrid();
    }

    private void toggleFullscreen() {
        if (!viewerShowing && !fullscreen) {
            if (model.isEmpty()) return;
            openViewer(Math.max(0, thumbList.getSelectedIndex()));
        }
        GraphicsDevice dev = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        if (!fullscreen) {
            normalBounds = getBounds();
            fullscreen = true;
            dispose();
            setUndecorated(true);
            setBars(false);
            if (dev.isFullScreenSupported()) dev.setFullScreenWindow(this);
            else { setExtendedState(MAXIMIZED_BOTH); setVisible(true); }
        } else {
            fullscreen = false;
            if (dev.getFullScreenWindow() == this) dev.setFullScreenWindow(null);
            dispose();
            setUndecorated(false);
            setBars(true);
            setVisible(true);
            setExtendedState(NORMAL);
            if (normalBounds != null) setBounds(normalBounds);
        }
        viewer.requestFocusInWindow();
    }

    private void setBars(boolean visible) {
        mainBar.setVisible(visible);
        viewerBar.setVisible(visible);
        status.setVisible(visible);
    }

    // ------------------------------------------------------------------ errors

    private static String rootMessage(Throwable t) {
        Throwable c = t;
        while (c.getCause() != null) c = c.getCause();
        return c.getMessage() != null ? c.getMessage() : c.getClass().getSimpleName();
    }

    private void showError(String title, Throwable t) {
        JOptionPane.showMessageDialog(this, title + ":\n" + rootMessage(t), APP_NAME, JOptionPane.ERROR_MESSAGE);
    }
}
