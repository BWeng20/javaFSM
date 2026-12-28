package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads and writes the text of a file. The encoding is kept.
 */
public final class ScxmlFile {

    private static final String BYTE_ORDER_MARK = "\uFEFF";
    private static final Pattern ENCODING = Pattern.compile("^<\\?xml\\s[^>]*?encoding\\s*=\\s*[\"']([^\"']+)[\"']");

    private final Path path;
    private final Charset charset;
    private final boolean hasByteOrderMark;
    private final String text;
    private byte @Nullable [] lastContent;

    /**
     * Reads a file.
     */
    public ScxmlFile(@NotNull Path path) throws IOException {
        this.path = path;
        lastContent = Files.readAllBytes(path);
        charset = findCharset(lastContent);
        String content;
        try {
            content = charset.newDecoder().decode(ByteBuffer.wrap(lastContent)).toString();
        } catch (CharacterCodingException e) {
            throw new IOException(path + " is no text with encoding " + charset, e);
        }
        hasByteOrderMark = content.startsWith(BYTE_ORDER_MARK);
        text = hasByteOrderMark ? content.substring(1) : content;
    }

    /**
     * @param lastContent The existing content or null if the file doesn't exist.
     */
    private ScxmlFile(@NotNull Path path, @NotNull Charset charset, boolean hasByteOrderMark,
                      byte @Nullable [] lastContent) {
        this.path = path;
        this.charset = charset;
        this.hasByteOrderMark = hasByteOrderMark;
        this.text = "";
        this.lastContent = lastContent;
    }

    /**
     * Gets a file for a text that was not read from a file.
     */
    public static @NotNull ScxmlFile create(@NotNull Path path) {
        return new ScxmlFile(path, StandardCharsets.UTF_8, false, null);
    }

    /**
     * Gets another file with the same encoding.
     */
    public @NotNull ScxmlFile withPath(@NotNull Path newPath) {
        return new ScxmlFile(newPath, charset, hasByteOrderMark, null);
    }

    private static @NotNull Charset findCharset(byte @NotNull [] content) throws IOException {
        if (content.length > 1 && (content[0] == (byte) 0xFE && content[1] == (byte) 0xFF)) {
            return StandardCharsets.UTF_16BE;
        }
        if (content.length > 1 && (content[0] == (byte) 0xFF && content[1] == (byte) 0xFE)) {
            return StandardCharsets.UTF_16LE;
        }
        Matcher matcher = ENCODING.matcher(new String(content, 0, Math.min(content.length, 200), StandardCharsets.ISO_8859_1));
        try {
            return matcher.find() ? Charset.forName(matcher.group(1)) : StandardCharsets.UTF_8;
        } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
            throw new IOException("Unknown encoding " + matcher.group(1), e);
        }
    }

    public @NotNull Path getPath() {
        return path;
    }

    /**
     * Gets the text that was read, without byte order mark.
     */
    public @NotNull String getText() {
        return text;
    }

    /**
     * Checks if the file contains something else than the last content that was read or written.
     */
    public boolean isChangedOutside() throws IOException {
        return Files.exists(path) && !Arrays.equals(lastContent, Files.readAllBytes(path));
    }

    /**
     * Writes a new text.
     */
    public void write(@NotNull String newText) throws IOException {
        byte[] content;
        try {
            // Unknown characters must not be replaced silently.
            CharBuffer characters = CharBuffer.wrap(hasByteOrderMark ? BYTE_ORDER_MARK + newText : newText);
            ByteBuffer buffer = charset.newEncoder().encode(characters);
            content = new byte[buffer.remaining()];
            buffer.get(content);
        } catch (CharacterCodingException e) {
            throw new IOException("Some characters can't be stored with the encoding " + charset + " of the file", e);
        }
        Files.write(path, content);
        lastContent = content;
    }
}
