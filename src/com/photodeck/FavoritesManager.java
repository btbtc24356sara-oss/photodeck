package com.photodeck;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Stores favourite images (as absolute paths) using Java serialization (a String[] with a strict input filter). */
public class FavoritesManager {
    private final Set<String> favorites = new HashSet<>();
    private final File store = new File(Settings.DIR, "favorites.ser");
    private String lastError;

    public FavoritesManager() {
        load();
    }

    private void load() {
        if (!store.isFile()) return;
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(store))) {
            in.setObjectInputFilter(ObjectInputFilter.Config.createFilter("java.lang.String;!*"));
            Object o = in.readObject();
            if (o instanceof String[]) favorites.addAll(Arrays.asList((String[]) o));
        } catch (IOException | ClassNotFoundException e) {
            lastError = "Could not load favorites: " + e.getMessage();
            System.err.println(lastError);
        }
    }

    public boolean isFavorite(File f) {
        return favorites.contains(f.getAbsolutePath());
    }

    /** Toggles the favourite flag and saves. Returns the new state. */
    public boolean toggle(File f) {
        String key = f.getAbsolutePath();
        boolean now = favorites.add(key);
        if (!now) favorites.remove(key);
        save();
        return now;
    }

    public int count() { return favorites.size(); }

    public String getLastError() { return lastError; }

    private void save() {
        lastError = null;
        try {
            Files.createDirectories(Settings.DIR.toPath());
            try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(store))) {
                out.writeObject(favorites.toArray(new String[0]));
            }
        } catch (IOException e) {
            lastError = "Could not save favorites: " + e.getMessage();
        }
    }
}
