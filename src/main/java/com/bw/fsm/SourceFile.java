package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Location of a document: A local file or a file of a package.
 */
public final class SourceFile {

    private final @Nullable Path path;
    private final @Nullable FsmPackage fsm_package;
    private final String name;

    private SourceFile(@Nullable Path path, @Nullable FsmPackage fsm_package, @NotNull String name) {
        this.path = path;
        this.fsm_package = fsm_package;
        this.name = name;
    }

    public static @NotNull SourceFile local(@NotNull Path path) {
        return new SourceFile(path, null, path.toString());
    }

    /**
     * The file with the FSM to start.
     */
    public static @NotNull SourceFile main_of(@NotNull FsmPackage fsm_package) {
        return new SourceFile(null, fsm_package, fsm_package.get_main());
    }

    /**
     * The local file or null if it's part of a package.
     */
    public @Nullable Path get_path() {
        return path;
    }

    /**
     * Finds another file of the same package. Returns null if there is no such file or no package.
     */
    @Nullable
    SourceFile find_in_package(@NotNull String relative_path) {
        final String found = fsm_package == null ? null : fsm_package.find(name, relative_path);
        return found == null ? null : new SourceFile(null, fsm_package, found);
    }

    /**
     * Different for a local file and a package file with the same path.
     */
    @NotNull String unique_name() {
        return (path == null ? "package:" : "file:") + name;
    }

    /**
     * True for a serialized FSM.
     */
    boolean is_binary() {
        return name.toLowerCase(Locale.ROOT).endsWith(".rfsm");
    }

    public @NotNull String read() throws IOException {
        if (path != null)
            return Files.readString(path, StandardCharsets.UTF_8);
        final String content = fsm_package == null ? null : fsm_package.get_content(name);
        if (content == null)
            throw new FileNotFoundException(String.format("The package doesn't contain '%s'", name));
        return content;
    }

    @Override
    public String toString() {
        return name;
    }
}
