package com.bw.fsm.eventIoProcessor;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * The place where a program accepts connections.
 *
 * @param is_unix True for a domain socket.
 * @param name    Host and port or the absolute path of a domain socket, always with "/" as separator.
 */
public record RemoteServer(boolean is_unix, @NotNull String name) {

    static final String TCP_SCHEME = "ws://";

    /**
     * Scheme for domain sockets.
     */
    static final String UNIX_SCHEME = "ws+unix://";

    public static @NotNull RemoteServer tcp(@NotNull String server) {
        return new RemoteServer(false, server);
    }

    public static @NotNull RemoteServer unix(@NotNull Path path) {
        final String text = path.toAbsolutePath().toString();
        return new RemoteServer(true, File.separatorChar == '\\' ? text.replace('\\', '/') : text);
    }

    /**
     * The address without the path of the session.
     */
    @Override
    public String toString() {
        if (!is_unix)
            return TCP_SCHEME + name;
        final StringBuilder address = new StringBuilder(UNIX_SCHEME);
        if (!name.startsWith("/"))
            address.append('/');
        name.codePoints().forEach(c -> {
            if ("%?#@".indexOf(c) >= 0 || RemoteAddress.is_space(c)) {
                for (byte b : Character.toString(c).getBytes(StandardCharsets.UTF_8))
                    address.append(String.format("%%%02X", b));
            } else {
                address.appendCodePoint(c);
            }
        });
        return address.append(':').toString();
    }
}
