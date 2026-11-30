package com.photodeck;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import javax.swing.JPanel;

/** Displays one image with zoom (wheel), pan (drag), fit-to-window and rotation. */
public class ViewerPanel extends JPanel {
    private BufferedImage image;
    private String message = "No image";
    private int rotation;          // 0, 90, 180, 270
    private boolean fit = true;
    private double zoom = 1.0;
    private double panX, panY;
    private Point dragStart;
    private double startPanX, startPanY;
    private Runnable onChange = () -> { };
    private Runnable onDoubleClick = () -> { };

    public ViewerPanel() {
        setBackground(new Color(0x1E1E1E));
        setFocusable(true);
        addMouseWheelListener(e -> zoomBy(e.getPreciseWheelRotation() < 0 ? 1.15 : 1 / 1.15, e.getPoint()));
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                dragStart = e.getPoint();
                startPanX = panX;
                startPanY = panY;
                setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            }
            @Override public void mouseReleased(MouseEvent e) {
                dragStart = null;
                setCursor(Cursor.getDefaultCursor());
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (dragStart == null || image == null) return;
                panX = startPanX + e.getX() - dragStart.x;
                panY = startPanY + e.getY() - dragStart.y;
                repaint();
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) onDoubleClick.run();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    public void setOnChange(Runnable r) { onChange = r; }

    public void setOnDoubleClick(Runnable r) { onDoubleClick = r; }

    public void setImage(BufferedImage img) {
        image = img;
        message = null;
        rotation = 0;
        fit = true;
        panX = panY = 0;
        repaint();
        onChange.run();
    }

    public void setMessage(String msg) {
        image = null;
        message = msg;
        repaint();
        onChange.run();
    }

    public boolean hasImage() { return image != null; }

    public int getImageWidth() { return image == null ? 0 : image.getWidth(); }

    public int getImageHeight() { return image == null ? 0 : image.getHeight(); }

    public int getRotation() { return rotation; }

    public int getZoomPercent() { return (int) Math.round(getScale() * 100); }

    private double rotatedWidth() { return rotation % 180 == 0 ? image.getWidth() : image.getHeight(); }

    private double rotatedHeight() { return rotation % 180 == 0 ? image.getHeight() : image.getWidth(); }

    private double getScale() {
        if (image == null || getWidth() <= 0 || getHeight() <= 0) return zoom;
        if (fit) return Math.min(getWidth() / rotatedWidth(), getHeight() / rotatedHeight());
        return zoom;
    }

    public void zoomBy(double factor, Point around) {
        if (image == null) return;
        double s = getScale();
        double ns = Math.max(0.02, Math.min(32.0, s * factor));
        double real = ns / s;
        fit = false;
        zoom = ns;
        double cx = getWidth() / 2.0, cy = getHeight() / 2.0;
        Point p = around != null ? around : new Point((int) cx, (int) cy);
        panX = p.x - cx - (p.x - cx - panX) * real;
        panY = p.y - cy - (p.y - cy - panY) * real;
        repaint();
        onChange.run();
    }

    public void fitToWindow() {
        fit = true;
        panX = panY = 0;
        repaint();
        onChange.run();
    }

    public void actualSize() {
        if (image == null) return;
        fit = false;
        zoom = 1.0;
        panX = panY = 0;
        repaint();
        onChange.run();
    }

    public void rotate(int degrees) {
        if (image == null) return;
        rotation = ((rotation + degrees) % 360 + 360) % 360;
        panX = panY = 0;
        repaint();
        onChange.run();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (image == null) {
            g.setColor(new Color(0xBBBBBB));
            g.setFont(getFont().deriveFont(Font.PLAIN, 16f));
            String text = message == null ? "" : message;
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, getHeight() / 2);
        } else {
            double s = getScale();
            AffineTransform at = new AffineTransform();
            at.translate(getWidth() / 2.0 + panX, getHeight() / 2.0 + panY);
            at.scale(s, s);
            at.rotate(Math.toRadians(rotation));
            at.translate(-image.getWidth() / 2.0, -image.getHeight() / 2.0);
            g.drawImage(image, at, null);
        }
        g.dispose();
    }
}
