package com.photodeck;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** Entry point of PhotoDeck - a desktop image viewer and slideshow application. */
public class Main {
    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // fall back to the default Swing look and feel
        }
        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame();
            frame.setVisible(true);
            if (args.length > 0) {
                frame.loadFolder(new java.io.File(args[0]));
            } else {
                frame.openLastFolder();
            }
        });
    }
}
