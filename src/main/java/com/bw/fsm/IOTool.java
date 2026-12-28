package com.bw.fsm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;

public final class IOTool {


    public static @NotNull String getFileExtension(@NotNull Path path) {
        return getFileExtension(path.getFileName().toString());
    }

    public static @NotNull String getFileExtension(@NotNull String fileName) {
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex >= 0) {
            return fileName.substring(dotIndex + 1);
        }
        return "";
    }

    /**
     * Split an OS path list.
     */
    public static @NotNull java.util.List<Path> splitPaths(@Nullable String paths) {
        if (paths != null) {
            return Arrays.stream(paths.split(File.pathSeparator)).map(Paths::get).toList();
        } else {
            return Collections.emptyList();
        }
    }
}
