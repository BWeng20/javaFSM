package com.bw.fsm.server;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * @param address         Port 0 means any free port.
 * @param token           If set, clients have to log in. Mandatory if the server can be reached by other computers.
 * @param allowed_origins Web pages that are allowed to connect, e.g. "http://localhost:8080". Browsers permit all pages
 *                        to connect to local servers, so others are rejected.
 */
public record TraceServerOptions(@NotNull InetSocketAddress address, @Nullable String token,
                                 @NotNull List<String> allowed_origins) {

    /**
     * Options for a server that can be used by local programs only.
     */
    public static @NotNull TraceServerOptions local(int port, @Nullable String token) {
        try {
            final InetAddress localhost = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            return new TraceServerOptions(new InetSocketAddress(localhost, port), token, List.of());
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }
}
