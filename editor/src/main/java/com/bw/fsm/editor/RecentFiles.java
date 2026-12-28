package com.bw.fsm.editor;

import org.jetbrains.annotations.NotNull;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

/**
 * The files that were used last, the latest one is the first.
 */
final class RecentFiles {

    static final int MAX_FILES = 10;

    private final List<Path> files = new ArrayList<>();

    /**
     * @param text The result of {@link #toString()}, possibly empty.
     */
    RecentFiles(@NotNull String text) {
        text.lines().filter(line -> !line.isBlank()).forEach(line -> {
            try {
                files.add(Path.of(line));
            } catch (InvalidPathException e) {
                // Written by something else
            }
        });
    }

    @NotNull List<Path> getFiles() {
        return Collections.unmodifiableList(files);
    }

    void add(@NotNull Path file) {
        files.remove(file);
        files.addFirst(file);
        // The space for preferences is limited.
        while (files.size() > MAX_FILES || files.size() > 1 && toString().length() > Preferences.MAX_VALUE_LENGTH) {
            files.removeLast();
        }
    }

    void remove(@NotNull Path file) {
        files.remove(file);
    }

    /**
     * Gets the text to store.
     */
    @Override
    public String toString() {
        return files.stream().map(Path::toString).collect(Collectors.joining("\n"));
    }
}
