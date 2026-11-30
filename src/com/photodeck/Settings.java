package com.photodeck;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;

/** Small persistent settings store (last folder, slideshow delay) kept in the user's home folder. */
public class Settings {
    public static final File DIR = new File(System.getProperty("user.home"), ".photodeck");
    private final File file = new File(DIR, "settings.properties");
    private final Properties props = new Properties();

    public Settings() {
        if (file.isFile()) {
            try (InputStream in = new FileInputStream(file)) {
                props.load(in);
            } catch (IOException e) {
                System.err.println("Could not read settings: " + e.getMessage());
            }
        }
    }

    public File getLastFolder() {
        String s = props.getProperty("lastFolder");
        if (s == null) return null;
        File f = new File(s);
        return f.isDirectory() ? f : null;
    }

    public void setLastFolder(File f) {
        props.setProperty("lastFolder", f.getAbsolutePath());
        save();
    }

    public int getSlideSeconds() {
        try {
            return Math.max(1, Math.min(60, Integer.parseInt(props.getProperty("slideSeconds", "3"))));
        } catch (NumberFormatException e) {
            return 3;
        }
    }

    public void setSlideSeconds(int seconds) {
        props.setProperty("slideSeconds", String.valueOf(seconds));
        save();
    }

    private void save() {
        try {
            Files.createDirectories(DIR.toPath());
            try (OutputStream out = new FileOutputStream(file)) {
                props.store(out, "PhotoDeck settings");
            }
        } catch (IOException e) {
            System.err.println("Could not save settings: " + e.getMessage());
        }
    }
}
