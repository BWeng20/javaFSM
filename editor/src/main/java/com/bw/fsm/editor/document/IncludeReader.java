package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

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

    private static final Pattern XML_DECLARATION = Pattern.compile("^\\s*<\\?xml\\s[^>]*\\?>");

    private final Map<Path, IncludedFile> files = new HashMap<>();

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
        if (containingFile == null) {
            throw new DocumentException("\"" + href + "\" can't be found before the document is stored");
        }
        try {
            // Same as in the runtime: first as relative path, also with a leading "/".
            Path path = containingFile.toAbsolutePath().resolveSibling(href.replaceFirst("^[/\\\\]+", "")).normalize();
            Path original = Path.of(href);
            if (!Files.isRegularFile(path) && original.isAbsolute()) {
                path = original.normalize();
            }
            IncludedFile file = files.get(path);
            if (file == null) {
                if (!Files.isRegularFile(path)) {
                    throw new DocumentException("The included file \"" + href + "\" doesn't exist");
                }
                String text = XML_DECLARATION.matcher(new ScxmlFile(path).getText()).replaceFirst("");
                file = new IncludedFile(path, XmlDocument.parseContent(text, Map.of()).root);
                files.put(path, file);
            }
            return file;
        } catch (IOException | InvalidPathException e) {
            throw new DocumentException("The included file \"" + href + "\" can't be read: " + e.getMessage(), e);
        }
    }
}
