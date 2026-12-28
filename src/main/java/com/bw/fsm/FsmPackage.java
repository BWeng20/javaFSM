package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * An FSM with all files it needs, e.g. scripts and the documents of invoked FSMs.<br>
 * The files are only kept in memory. Names are relative paths with "/" as separator.
 */
public final class FsmPackage {

    private final String main;
    private final Map<String, String> files = new TreeMap<>();

    /**
     * @param main  Name of the file with the FSM to start.
     * @param files Contents by name.
     * @throws IllegalArgumentException If a name is not valid or if the main file is missing.
     */
    public FsmPackage(@NotNull String main, @NotNull Map<String, String> files) {
        this.main = get_file_name(main);
        for (var file : files.entrySet()) {
            if (this.files.put(get_file_name(file.getKey()), file.getValue()) != null)
                throw new IllegalArgumentException(String.format("The package contains '%s' twice", file.getKey()));
        }
        if (!this.files.containsKey(this.main))
            throw new IllegalArgumentException(String.format("The package doesn't contain '%s'", main));
    }

    private static @NotNull String get_file_name(@NotNull String name) {
        if (name.startsWith("/") || name.startsWith("\\") || name.contains(":"))
            throw new IllegalArgumentException(String.format("'%s' is not a relative path", name));
        final String file_name = join("", name);
        if (file_name == null || file_name.isEmpty())
            throw new IllegalArgumentException(String.format("'%s' is not a path inside the package", name));
        return file_name;
    }

    /**
     * Returns null if the result is outside the package.
     */
    private static @Nullable String join(@NotNull String folder, @NotNull String path) {
        final Deque<String> parts = new ArrayDeque<>();
        for (String part : (folder + "/" + path).split("[/\\\\]")) {
            if (part.equals("..")) {
                if (parts.pollLast() == null)
                    return null;
            } else if (!part.isEmpty() && !part.equals(".")) {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }

    /**
     * Name of the file with the FSM to start.
     */
    public @NotNull String get_main() {
        return main;
    }

    /**
     * Names of all files.
     */
    public @NotNull Set<String> get_file_names() {
        return Collections.unmodifiableSet(files.keySet());
    }

    @Nullable
    String get_content(@NotNull String name) {
        return files.get(name);
    }

    /**
     * Finds a file relative to the folder of another one. Returns null if there is no such file.
     */
    @Nullable
    String find(@NotNull String containing_file, @NotNull String path) {
        final int end_of_folder = containing_file.lastIndexOf('/');
        final String name = join(end_of_folder < 0 ? "" : containing_file.substring(0, end_of_folder), path);
        return name != null && files.containsKey(name) ? name : null;
    }

    @Override
    public String toString() {
        return main + " " + files.keySet();
    }
}
