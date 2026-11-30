package com.photodeck;

import java.io.File;
import java.util.Objects;

/** One image file shown in the library. */
public class ImageEntry implements Comparable<ImageEntry> {
    private final File file;

    public ImageEntry(File file) {
        this.file = Objects.requireNonNull(file);
    }

    public File getFile() { return file; }

    public String getName() { return file.getName(); }

    public long getSize() { return file.length(); }

    @Override
    public int compareTo(ImageEntry other) {
        return getName().compareToIgnoreCase(other.getName());
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ImageEntry && ((ImageEntry) o).file.equals(file);
    }

    @Override
    public int hashCode() { return file.hashCode(); }

    @Override
    public String toString() { return getName(); }
}
