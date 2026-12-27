package com.bw.fsm;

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

    public void add(IncludePaths other) {
        add(other.includePaths);
    }

    public IncludePaths(Collection<Path> paths) {
        add(paths);
    }

    public void add(Collection<Path> paths) {
        for (Path p : paths)
            this.add(p);
    }

    public void add(Path path) {
        if (path != null)
            includePaths.add(path);
    }

    /**
     * Try to resolve the file name relative to the working directory or include paths.
     */
    public Path resolvePath(String ps) throws FileNotFoundException {
        return resolvePath(ps, null, true);
    }

    /**
     * Finds a file. The search order is:<ol>
     * <li>Relative to the file that contains the path.</li>
     * <li>The working directory, if "search_working_directory" is set or if there is no such file.</li>
     * <li>The include paths.</li>
     * <li>The path is absolute.</li>
     * </ol>
     */
    public Path resolvePath(String ps, @Nullable Path containing_file, boolean search_working_directory) throws FileNotFoundException {
        // The path of a URL like "file:a.scxml" starts with "/".
        String relative = ps;
        while (relative.startsWith("\\") || relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        List<Path> folders = new ArrayList<>();
        if (containing_file != null)
            folders.add(containing_file.toAbsolutePath().getParent());
        if (containing_file == null || search_working_directory)
            folders.add(Paths.get(""));
        folders.addAll(this.includePaths);

        try {
            for (Path folder : folders) {
                Path file = folder.resolve(relative);
                if (Files.exists(file))
                    return file;
            }
            Path absolute = Paths.get(ps);
            if (absolute.getRoot() != null && Files.exists(absolute))
                return absolute;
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
    public void addPaths(String paths) {
        add(IOTool.splitPaths(paths));
    }
}
