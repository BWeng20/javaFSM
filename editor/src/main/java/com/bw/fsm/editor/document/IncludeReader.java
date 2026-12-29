package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the files of "xi:include" elements. Each file is read only once.
 */
final class IncludeReader {

    /**
     * The content of an included file.
     *
     * @param path The file.
     * @param root Contains the elements of the file.
     */
    record IncludedFile(@NotNull Path path, @NotNull XmlElement root) {
    }

    private final Map<Path, IncludedFile> files = new HashMap<>();
    private final List<Path> includePaths;

    /**
     * @param includePaths The folders to search if a file is not found beside the file that includes it.
     */
    IncludeReader(@NotNull List<Path> includePaths) {
        this.includePaths = includePaths;
    }

    /**
     * Reads the file of an element. Same limits as in the runtime: only complete files, included as text.
     *
     * @param containingFile The file that contains the element or null if this is unknown.
     * @throws DocumentException If this is not possible.
     */
    @NotNull IncludedFile read(@NotNull XmlElement include, @Nullable Path containingFile) throws DocumentException {
        String href = include.getValue("href");
        if (href == null) {
            throw new DocumentException("The include has no \"href\"");
        }
        if (!"text".equals(include.getValue("parse")) || include.getValue("xpointer") != null) {
            throw new DocumentException("\"" + href + "\" can't be included, only parse=\"text\" without \"xpointer\" is supported");
        }
        try {
            Path path = find(href, containingFile);
            if (path == null) {
                throw new DocumentException(containingFile == null
                        ? "\"" + href + "\" can't be found before the document is stored"
                        : "The included file \"" + href + "\" doesn't exist");
            }
            IncludedFile file = files.get(path);
            if (file == null) {
                String text = XmlDocument.removeDeclaration(new ScxmlFile(path).getText());
                file = new IncludedFile(path, XmlDocument.parseContent(text, Map.of()).root);
                files.put(path, file);
            }
            return file;
        } catch (IOException | InvalidPathException e) {
            throw new DocumentException("The included file \"" + href + "\" can't be read: " + e.getMessage(), e);
        }
    }

    /**
     * Same order as in the runtime: beside the file that includes it, in the include paths, then as absolute path.
     *
     * @return null if there is no such file.
     */
    private @Nullable Path find(@NotNull String href, @Nullable Path containingFile) {
        // Also a path with a leading "/" is relative.
        String relative = href.replaceFirst("^[/\\\\]+", "");
        List<Path> candidates = new ArrayList<>();
        if (containingFile != null) {
            candidates.add(containingFile.toAbsolutePath().resolveSibling(relative));
        }
        includePaths.forEach(folder -> candidates.add(folder.resolve(relative)));
        Path original = Path.of(href);
        if (original.getRoot() != null) {
            candidates.add(original);
        }
        return candidates.stream().filter(Files::isRegularFile).findFirst()
                .map(path -> path.toAbsolutePath().normalize()).orElse(null);
    }
}
