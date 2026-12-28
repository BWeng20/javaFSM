package com.bw.fsm.ui.client;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft;
import org.java_websocket.exceptions.InvalidDataException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.handshake.ServerHandshakeBuilder;
import org.java_websocket.server.WebSocketServer;

import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Waits for a web page with FSMs. Pages can't accept connections, so they have to connect to this program.<br>
 * Only one page can be connected at the same time. If it is gone, e.g. because it was loaded again, the next one is
 * accepted.
 */
public final class BrowserConnection implements Connection {

    /**
     * Informed about the state of the server, in addition to the messages of the page.
     */
    public interface Listener extends Connection.Listener {
        /**
         * Now a page can connect.
         */
        void waitingForPage(@NotNull String address);

        /**
         * Waiting is not possible, e.g. because the port is already used. The connection can't be used anymore.
         */
        void waitingFailed(@NotNull String reason);
    }

    /**
     * Browsers permit all web pages to connect to local servers. So only pages of a server on the same computer are
     * accepted.
     */
    private static final Pattern LOCAL_ORIGIN = Pattern.compile("https?://(localhost|127\\.0\\.0\\.1|\\[::1])(:[0-9]+)?");
    private static final Executor DELAY = CompletableFuture.delayedExecutor(2, TimeUnit.MILLISECONDS);

    private final Executor executor;
    private final Listener listener;
    private final Server server;

    /**
     * The current page. Only used by the executor.
     */
    private @Nullable WebSocket page;
    private volatile boolean closed;

    /**
     * Starts to wait.
     *
     * @param port     Only programs on this computer can connect to it. 0 means any free port.
     * @param executor Executes all calls of the listener one after the other. All methods of the connection have to be
     *                 called by the same thread.
     */
    public BrowserConnection(int port, @NotNull Executor executor, @NotNull Listener listener) {
        this.executor = executor;
        this.listener = listener;
        server = new Server(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        server.start();
    }

    @Override
    public void send(@NotNull String message) {
        if (page != null && page.isOpen()) {
            page.send(message);
            checkSent(page);
        }
    }

    /**
     * The server of Java-WebSocket (at least up to 1.6.1) can miss a message, it would stay in the queue until the next
     * one is sent.
     */
    private void checkSent(@NotNull WebSocket socket) {
        DELAY.execute(() -> {
            if (socket.hasBufferedData() && socket.isOpen()) {
                server.onWriteDemand(socket);
                checkSent(socket);
            }
        });
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            // Waits for the threads of the server, which possibly wait for the executor.
            Thread thread = new Thread(() -> {
                try {
                    server.stop(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "Close browser connection");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private final class Server extends WebSocketServer {

        Server(@NotNull InetSocketAddress address) {
            super(address, 1);
            setDaemon(true);
            setTcpNoDelay(true);
            // On Windows several programs could use the same port, all others need it for a fast restart.
            setReuseAddr(!System.getProperty("os.name", "").startsWith("Windows"));
        }

        private void execute(@NotNull Runnable action) {
            executor.execute(() -> {
                if (!closed) {
                    action.run();
                }
            });
        }

        @Override
        public ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(WebSocket socket, Draft draft,
                ClientHandshake request) throws InvalidDataException {
            // Only browsers send the origin.
            if (request.hasFieldValue("Origin") && !LOCAL_ORIGIN.matcher(request.getFieldValue("Origin")).matches()) {
                throw new InvalidDataException(CloseFrame.POLICY_VALIDATION, "Origin is not allowed");
            }
            return super.onWebsocketHandshakeReceivedAsServer(socket, draft, request);
        }

        @Override
        public void onStart() {
            execute(() -> listener.waitingForPage("ws://127.0.0.1:" + getPort()));
        }

        @Override
        public void onOpen(WebSocket socket, ClientHandshake handshake) {
            execute(() -> {
                if (page == null) {
                    page = socket;
                } else {
                    socket.close(CloseFrame.TRY_AGAIN_LATER, "Another page is already connected");
                }
            });
        }

        @Override
        public void onMessage(WebSocket socket, String message) {
            // The next message is not read until this one is handled, so a page can't flood the client.
            CountDownLatch handled = new CountDownLatch(1);
            executor.execute(() -> {
                try {
                    if (!closed && page == socket) {
                        listener.messageReceived(message);
                    }
                } finally {
                    handled.countDown();
                }
            });
            try {
                handled.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
            execute(() -> {
                if (page == socket) {
                    page = null;
                    listener.connectionClosed(reason.isEmpty() ? "The page was closed" : reason);
                }
            });
        }

        @Override
        public void onError(WebSocket socket, Exception error) {
            // Errors of a page are followed by its end.
            if (socket == null) {
                execute(() -> {
                    close();
                    listener.waitingFailed(error instanceof BindException
                            ? "Port " + getAddress().getPort() + " is already used by another program"
                            : error.toString());
                });
            }
        }
    }
}
