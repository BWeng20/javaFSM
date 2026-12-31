package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Gets the text of files, so documents can also be read with older versions of the included files.
 */
@FunctionalInterface
public interface TextSource {

    /**
     * Reads the current files.
     */
    TextSource FILES = path -> Files.isRegularFile(path) ? new ScxmlFile(path).getText() : null;

    /**
     * Gets the text of a file, without byte order mark.
     *
     * @param path The absolute and normalized path.
     * @return null if there is no such file.
     */
    @Nullable String read(@NotNull Path path) throws IOException;
}
