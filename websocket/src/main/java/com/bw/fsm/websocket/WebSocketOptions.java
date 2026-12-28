package com.bw.fsm.websocket;

import com.bw.fsm.Arguments;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * @param address         Address to accept connections, port 0 means any free port. If it is null, other programs can
 *                        only answer.
 * @param socket_path     Path of a domain socket to accept connections of programs on the same computer. This is faster.
 *                        Can be combined with an address. The file is created and also removed. Only the same user can
 *                        connect, on Windows the permissions of the folder are used.
 * @param host            Name or IP under which other programs reach this one. The IP of the address if null.
 * @param token           If set, programs that connect to this one have to know it. Also used to connect to others that
 *                        need a token. Mandatory if the address can be reached by other computers.
 * @param allowed_origins Web pages that are allowed to connect, e.g. "https://example.com". Browsers permit all pages to
 *                        connect to local servers, so others are rejected. Pages of a server on the same computer
 *                        ("localhost" or "127.0.0.1") are always allowed, as local programs can connect too.
 * @param timeout         Maximal time to connect to another program and to wait for a confirmation.
 */
public record WebSocketOptions(@Nullable InetSocketAddress address, @Nullable Path socket_path, @Nullable String host,
                               @Nullable String token, @NotNull List<String> allowed_origins, @NotNull Duration timeout) {

    private static final Pattern LOCAL_ORIGIN = Pattern.compile("https?://(localhost|127\\.0\\.0\\.1|\\[::1])(:[0-9]+)?");

    boolean is_allowed_origin(@NotNull String origin) {
        return LOCAL_ORIGIN.matcher(origin).matches() || allowed_origins.contains(origin);
    }

    /**
     * Option for the port to receive events from other programs. 0 means any free port.<br>
     * The path of a domain socket is also possible.<br>
     * Without a port, sessions can only send events and get answers.
     */
    public static final Arguments.Option PORT_ARGUMENT = new Arguments.Option("ws:port").withValue();

    /**
     * Option for the token.
     */
    public static final Arguments.Option TOKEN_ARGUMENT = new Arguments.Option("ws:token").withValue();

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    /**
     * Options for a program that accepts no connections.
     */
    public static @NotNull WebSocketOptions without_port(@Nullable String token) {
        return new WebSocketOptions(null, null, null, token, List.of(), DEFAULT_TIMEOUT);
    }

    /**
     * Options to accept connections from local programs only.
     */
    public static @NotNull WebSocketOptions local(int port, @Nullable String token) {
        try {
            final InetAddress localhost = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            return new WebSocketOptions(new InetSocketAddress(localhost, port), null, null, token, List.of(),
                    DEFAULT_TIMEOUT);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Options to accept connections by a domain socket only.
     */
    public static @NotNull WebSocketOptions local(@NotNull Path socket_path, @Nullable String token) {
        return new WebSocketOptions(null, socket_path, null, token, List.of(), DEFAULT_TIMEOUT);
    }

    /**
     * Uses {@link #PORT_ARGUMENT} and {@link #TOKEN_ARGUMENT}.
     */
    public static @NotNull WebSocketOptions from_arguments(@NotNull Map<String, String> named_arguments)
            throws IllegalArgumentException {
        final String port = named_arguments.get(PORT_ARGUMENT.name);
        final String token = named_arguments.get(TOKEN_ARGUMENT.name);
        if (port == null)
            return without_port(token);
        if (port.indexOf('/') >= 0 || port.indexOf('\\') >= 0)
            return local(Path.of(port), token);
        try {
            final int number = Integer.parseInt(port.trim());
            if (number >= 0 && number <= 65535)
                return local(number, token);
        } catch (NumberFormatException e) {
            // Reported below
        }
        throw new IllegalArgumentException(String.format(
                "Illegal value '%s' for option '%s', a port number or the path of a domain socket is expected", port, PORT_ARGUMENT.name));
    }
}
