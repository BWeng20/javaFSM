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
 * Address of a session, e.g. "ws://127.0.0.1:5600/light" or "ws+unix:///run/fsm.sock:/light".
 *
 * @param server Null if the program accepts no connections, it can only be reached by a connection
 *               that it has opened itself.
 */
public record RemoteAddress(@Nullable RemoteServer server, @NotNull RemoteTarget target) {

    /**
     * Separates the path of a domain socket from the path of the session.
     */
    private static final String UNIX_PATH_END = ":/";

    private static final int DEFAULT_PORT = 80;

    /**
     * Host, possibly IPv6, and an optional port.
     */
    private static final Pattern SERVER_PATTERN = Pattern.compile("(\\[[^]]*]|[^:\\[]+)(?::(\\d{1,5}))?");

    /**
     * Start of an absolute path on Windows.
     */
    private static final Pattern DRIVE_PATTERN = Pattern.compile("/[A-Za-z]:/");

    public static boolean is_remote(@NotNull String target) {
        return has_scheme(target, RemoteServer.TCP_SCHEME) || has_scheme(target, RemoteServer.UNIX_SCHEME);
    }

    private static boolean has_scheme(@NotNull String address, @NotNull String scheme) {
        return address.regionMatches(true, 0, scheme, 0, scheme.length());
    }

    /**
     * The address as text.
     */
    @Override
    public String toString() {
        return (server == null ? RemoteServer.TCP_SCHEME : server) + "/" + target;
    }

    public static @NotNull RemoteAddress parse(@NotNull String address) throws IllegalArgumentException {
        try {
            if (!is_remote(address))
                throw new IllegalArgumentException("'ws://' or 'ws+unix://' is expected");
            final boolean is_unix = has_scheme(address, RemoteServer.UNIX_SCHEME);
            final String rest = address.substring((is_unix ? RemoteServer.UNIX_SCHEME : RemoteServer.TCP_SCHEME).length());
            if (rest.chars().anyMatch(c -> "?#@".indexOf(c) >= 0 || is_space(c)))
                throw new IllegalArgumentException("only host, port and path are supported");
            if (is_unix)
                return parse_unix(rest);
            final int end = rest.indexOf('/');
            final String server = end < 0 ? rest : rest.substring(0, end);
            final RemoteTarget target = RemoteTarget.parse(end < 0 ? "" : decode(rest.substring(end + 1)));
            if (!server.isEmpty())
                return new RemoteAddress(RemoteServer.tcp(normalize(server)), target);
            if (target.name() != null)
                throw new IllegalArgumentException("the host is missing");
            return new RemoteAddress(null, target);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(String.format("Illegal address '%s': %s", address, e.getMessage()), e);
        }
    }

    private static @NotNull RemoteAddress parse_unix(@NotNull String rest) {
        // The path can contain a drive, so it's the last one.
        final int end = rest.lastIndexOf(UNIX_PATH_END);
        if (end < 0)
            throw new IllegalArgumentException("':/' is expected after the path of the socket");
        final String path = decode(rest.substring(0, end));
        if (path.length() < 2 || path.charAt(0) != '/')
            throw new IllegalArgumentException("the path of the socket has to be absolute");
        final RemoteTarget target = RemoteTarget.parse(decode(rest.substring(end + UNIX_PATH_END.length())));
        return new RemoteAddress(new RemoteServer(true, DRIVE_PATTERN.matcher(path).lookingAt() ? path.substring(1) : path),
                target);
    }

    public static boolean is_space(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /**
     * Converts the host to lower case and adds the port if it is missing.
     */
    private static @NotNull String normalize(@NotNull String server) {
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
    private static @NotNull String decode(@NotNull String path) {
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
