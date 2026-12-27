package com.bw.fsm.eventIoProcessor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Address of a session, e.g. "ws://127.0.0.1:5600/light".
 *
 * @param server Host and port. Null if the program accepts no connections, it can only be reached by a connection
 *               that it has opened itself.
 */
public record RemoteAddress(@Nullable String server, @NotNull RemoteTarget target) {

    public static final String SCHEME = "ws://";

    private static final int DEFAULT_PORT = 80;

    /**
     * Host, possibly IPv6, and an optional port.
     */
    private static final Pattern SERVER_PATTERN = Pattern.compile("(\\[[^]]*]|[^:\\[]+)(?::(\\d{1,5}))?");

    public static boolean is_remote(String target) {
        return target.regionMatches(true, 0, SCHEME, 0, SCHEME.length());
    }

    public static RemoteAddress parse(String address) throws IllegalArgumentException {
        try {
            if (!is_remote(address))
                throw new IllegalArgumentException("'ws://' is expected");
            final String rest = address.substring(SCHEME.length());
            if (rest.chars().anyMatch(c -> "?#@".indexOf(c) >= 0 || is_space(c)))
                throw new IllegalArgumentException("only host, port and path are supported");
            final int end = rest.indexOf('/');
            final String server = end < 0 ? rest : rest.substring(0, end);
            final RemoteTarget target = RemoteTarget.parse(end < 0 ? "" : decode(rest.substring(end + 1)));
            if (!server.isEmpty())
                return new RemoteAddress(normalize(server), target);
            if (target.name() != null)
                throw new IllegalArgumentException("the host is missing");
            return new RemoteAddress(null, target);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(String.format("Illegal address '%s': %s", address, e.getMessage()), e);
        }
    }

    public static boolean is_space(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /**
     * Converts the host to lower case and adds the port if it is missing.
     */
    private static String normalize(String server) {
        final Matcher matcher = SERVER_PATTERN.matcher(server);
        if (matcher.matches()) {
            final int port = matcher.group(2) == null ? DEFAULT_PORT : Integer.parseInt(matcher.group(2));
            if (port <= 65535)
                return matcher.group(1).toLowerCase(Locale.ROOT) + ":" + port;
        }
        throw new IllegalArgumentException("wrong host or port");
    }

    /**
     * Replaces "%XX".
     */
    private static String decode(String path) {
        if (path.indexOf('%') < 0)
            return path;
        final byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        final ByteArrayOutputStream decoded = new ByteArrayOutputStream(bytes.length);
        for (int i = 0; i < bytes.length; ++i) {
            if (bytes[i] != '%') {
                decoded.write(bytes[i]);
                continue;
            }
            final int high = i + 2 < bytes.length ? Character.digit(bytes[i + 1], 16) : -1;
            final int low = i + 2 < bytes.length ? Character.digit(bytes[i + 2], 16) : -1;
            if (high < 0 || low < 0)
                throw new IllegalArgumentException("the path has a wrong encoding");
            decoded.write(high * 16 + low);
            i += 2;
        }
        try {
            // In contrast to "new String", illegal bytes are not replaced.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(decoded.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("the path has a wrong encoding");
        }
    }
}
