package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Tool to maintain include path, used for resolving files, loaded by FSMs.
 */
public class IncludePaths {
    private final List<Path> includePaths = new ArrayList<>();

    public IncludePaths() {
    }

    public void add(@NotNull IncludePaths other) {
        add(other.includePaths);
    }

    public IncludePaths(@NotNull Collection<Path> paths) {
        add(paths);
    }

    public void add(@NotNull Collection<Path> paths) {
        for (Path p : paths)
            this.add(p);
    }

    public void add(@Nullable Path path) {
        if (path != null)
            includePaths.add(path);
    }

    /**
     * Try to resolve the file name relative to the working directory or include paths.
     */
    public @Nullable Path resolvePath(@NotNull String ps) throws FileNotFoundException {
        return resolve(ps, null, true).get_path();
    }

    /**
     * Finds a file. The search order is:<ol>
     * <li>Relative to the file that contains the path.</li>
     * <li>The working directory, if "search_working_directory" is set, if there is no such file or if it's
     * part of a package.</li>
     * <li>The include paths.</li>
     * <li>The path is absolute.</li>
     * </ol>
     */
    public @NotNull SourceFile resolve(@NotNull String ps, @Nullable SourceFile containing_file,
                                       boolean search_working_directory) throws FileNotFoundException {
        // The path of a URL like "file:a.scxml" starts with "/".
        String relative = ps;
        while (relative.startsWith("\\") || relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        List<Path> folders = new ArrayList<>();
        final Path containing_path = containing_file == null ? null : containing_file.get_path();
        if (containing_path != null) {
            folders.add(containing_path.toAbsolutePath().getParent());
        } else if (containing_file != null) {
            final SourceFile file = containing_file.find_in_package(relative);
            if (file != null)
                return file;
        }
        if (containing_path == null || search_working_directory)
            folders.add(Paths.get(""));
        folders.addAll(this.includePaths);

        try {
            for (Path folder : folders) {
                Path file = folder.resolve(relative);
                if (Files.exists(file))
                    return SourceFile.local(file);
            }
            Path absolute = Paths.get(ps);
            if (absolute.getRoot() != null && Files.exists(absolute))
                return SourceFile.local(absolute);
        } catch (InvalidPathException e) {
            // Can't be a file
        }
        throw new FileNotFoundException(String.format("Can not resolve '%s'", ps));
    }

    /**
     * Adds paths from a system dependent path list.
     *
     * @param paths The path values, separated by system path separator char.
     */
    public void addPaths(@NotNull String paths) {
        add(IOTool.splitPaths(paths));
    }
}
