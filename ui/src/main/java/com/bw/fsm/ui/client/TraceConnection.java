package com.bw.fsm.ui.client;

import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

/**
 * WebSocket connection to a trace server.<br>
 * The next message is not read until the current one is handled. So a server with many traces can't flood the client.
 */
public final class TraceConnection {

    /**
     * All methods are called by the executor of the connection.
     */
    public interface Listener {
        void messageReceived(String message);

        /**
         * Called once if the connection failed or was closed by the server.
         */
        void connectionClosed(String reason);
    }

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();

    private final Executor executor;
    private final Listener listener;
    private final CompletableFuture<WebSocket> socket;

    /**
     * Only one message can be sent at the same time, so the next one has to wait for the previous one.
     */
    private CompletableFuture<WebSocket> sending;
    private boolean closed;

    /**
     * Starts to connect.
     *
     * @param executor Executes all calls of the listener one after the other. All methods of the connection have to be
     *                 called by the same thread.
     */
    public TraceConnection(URI uri, Executor executor, Listener listener) {
        this.executor = executor;
        this.listener = listener;
        socket = CLIENT.newWebSocketBuilder().connectTimeout(CONNECT_TIMEOUT).buildAsync(uri, new SocketListener());
        sending = socket;
        socket.whenCompleteAsync((webSocket, error) -> {
            if (error != null) {
                end(toText(error));
            }
        }, executor);
    }

    /**
     * Converts the input of the user, "ws://" is optional.
     *
     * @throws IllegalArgumentException If the address is not valid.
     */
    public static URI toUri(String address) {
        String text = address.trim();
        URI uri = URI.create(text.contains("://") ? text : "ws://" + text);
        if (uri.getHost() == null || uri.getPort() == -1
                || !("ws".equalsIgnoreCase(uri.getScheme()) || "wss".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Use <host>:<port>, e.g. 127.0.0.1:4711");
        }
        return uri;
    }

    public void send(String message) {
        sending = sending.thenCompose(webSocket -> webSocket.sendText(message, true));
        sending.whenCompleteAsync((webSocket, error) -> {
            if (error != null) {
                end(toText(error));
            }
        }, executor);
    }

    /**
     * Closes the connection. After that, the listener is not called anymore.
     */
    public void close() {
        closed = true;
        socket.thenAccept(WebSocket::abort);
    }

    private void end(String reason) {
        if (!closed) {
            close();
            listener.connectionClosed(reason);
        }
    }

    private static String toText(Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        String message = cause.getMessage();
        if (message == null && cause instanceof ConnectException) {
            return "No server found at this address";
        }
        return message == null ? cause.getClass().getSimpleName() : message;
    }

    private final class SocketListener implements WebSocket.Listener {

        private final StringBuilder buffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                executor.execute(() -> {
                    if (!closed) {
                        listener.messageReceived(message);
                        webSocket.request(1);
                    }
                });
            } else {
                webSocket.request(1);
            }
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            executor.execute(() -> end(reason.isEmpty() ? "Closed by the server" : reason));
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            executor.execute(() -> end(toText(error)));
        }
    }
}
