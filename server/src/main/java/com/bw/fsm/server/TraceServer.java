package com.bw.fsm.server;

import com.bw.fsm.FsmServer;
import com.bw.fsm.Log;
import com.bw.fsm.websocket.ServerSocketFactory;
import org.java_websocket.WebSocket;
import org.java_websocket.WebSocketImpl;
import org.java_websocket.drafts.Draft;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.exceptions.InvalidDataException;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.handshake.ServerHandshakeBuilder;
import org.java_websocket.server.WebSocketServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/**
 * WebSocket server for trace clients. It runs until it is closed.
 */
public final class TraceServer implements AutoCloseable {

    private static final int MAX_CONNECTIONS = 16;

    /**
     * Has to be large enough to upload packages.
     */
    private static final int MAX_REQUEST_SIZE = 16 * 1024 * 1024;

    /**
     * Maximal size of all requests of a client that are not handled yet.
     */
    private static final long MAX_PENDING_REQUESTS = 2L * MAX_REQUEST_SIZE;

    /**
     * Maximal number of messages that are not sent yet. If a client is slower, it misses traces.
     */
    private static final int MAX_PENDING_MESSAGES = 8;

    private static final long START_TIMEOUT_MS = 10_000;

    private final TraceHistory history;
    private final TraceServerOptions options;
    private final @Nullable FsmServer fsm_server;
    private final Set<Client> clients = ConcurrentHashMap.newKeySet();
    private final SocketServer socket_server;

    /**
     * Starts the server.
     *
     * @param fsm_server If set, clients can upload and start packages.
     */
    public TraceServer(@NotNull TraceHistory history, @NotNull TraceServerOptions options,
                       @Nullable FsmServer fsm_server) throws IOException {
        if (options.token() != null && options.token().isEmpty())
            throw new IllegalArgumentException("The token of the trace server must not be empty");
        if (options.address().isUnresolved())
            throw new IOException("Unknown address " + options.address());
        if (options.token() == null && !options.address().getAddress().isLoopbackAddress()) {
            throw new IllegalArgumentException(
                    String.format("The trace server needs a token to use the address %s", options.address()));
        }
        this.history = history;
        this.options = options;
        this.fsm_server = fsm_server;
        socket_server = new SocketServer(options.address());
        socket_server.start();
        try {
            socket_server.started.get(START_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new IOException("The start of the trace server was interrupted", e);
        } catch (ExecutionException | TimeoutException e) {
            close();
            final Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IOException(String.format("The trace server can't use %s: %s", options.address(), cause.getMessage()), cause);
        }
        Log.info("Trace server is listening on ws://%s:%d", get_address().getHostString(), get_address().getPort());
    }

    /**
     * The used address, contains the real port if port 0 was specified.
     */
    public @NotNull InetSocketAddress get_address() {
        return new InetSocketAddress(options.address().getAddress(), socket_server.getPort());
    }

    @Override
    public void close() {
        try {
            socket_server.stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        clients.forEach(Client::end);
    }

    private final class SocketServer extends WebSocketServer {

        final CompletableFuture<Void> started = new CompletableFuture<>();

        SocketServer(@NotNull InetSocketAddress address) {
            super(address, 1, List.of(new Draft_6455(List.of(), MAX_REQUEST_SIZE)));
            setWebSocketFactory(new ServerSocketFactory());
            setDaemon(true);
            // Traces are small and shall be shown immediately.
            setTcpNoDelay(true);
            // On Windows several programs could use the same port, all others need it for a fast restart.
            setReuseAddr(!System.getProperty("os.name", "").startsWith("Windows"));
        }

        @Override
        public ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(WebSocket socket, Draft draft, ClientHandshake request)
                throws InvalidDataException {
            // Only browsers send the origin.
            final String origin = request.getFieldValue("Origin");
            if (request.hasFieldValue("Origin") && !options.allowed_origins().contains(origin)) {
                Log.warn("Trace server: Rejected origin '%s'", origin);
                throw new InvalidDataException(CloseFrame.POLICY_VALIDATION, "Origin is not allowed");
            }
            if (getConnections().size() >= MAX_CONNECTIONS) {
                Log.warn("Trace server: Too many connections");
                throw new InvalidDataException(CloseFrame.TRY_AGAIN_LATER, "Too many connections");
            }
            return super.onWebsocketHandshakeReceivedAsServer(socket, draft, request);
        }

        @Override
        public void onStart() {
            started.complete(null);
        }

        @Override
        public void onOpen(WebSocket socket, ClientHandshake handshake) {
            final Client client = new Client((WebSocketImpl) socket);
            clients.add(client);
            socket.setAttachment(client);
            client.thread.start();
        }

        @Override
        public void onMessage(WebSocket socket, String message) {
            final Client client = socket.getAttachment();
            client.add_request(message);
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
            final Client client = socket.getAttachment();
            if (client != null)
                client.end();
        }

        @Override
        public void onError(@Nullable WebSocket socket, Exception error) {
            // Errors of a connection are always followed by its end.
            if (socket == null && !started.completeExceptionally(error))
                Log.error("Trace server: %s", error);
        }
    }

    /**
     * Handles the requests of a client and sends the traces. If the client is slow, only its own thread has to wait.
     */
    private final class Client implements Runnable {

        final Thread thread = Thread.ofVirtual().name("trace_client").unstarted(this);
        private final WebSocketImpl socket;
        private final Queue<String> requests = new ConcurrentLinkedQueue<>();
        private final AtomicLong pending_requests = new AtomicLong();
        private volatile boolean changed = false;
        private volatile boolean ended = false;

        Client(@NotNull WebSocketImpl socket) {
            this.socket = socket;
        }

        void add_request(@NotNull String request) {
            if (pending_requests.addAndGet(get_size(request)) > MAX_PENDING_REQUESTS) {
                socket.close(CloseFrame.POLICY_VALIDATION, "Too many requests");
                return;
            }
            requests.add(request);
            wake_up();
        }

        /**
         * Small requests need some memory too.
         */
        private static long get_size(@NotNull String request) {
            return request.length() + 100L;
        }

        void end() {
            ended = true;
            wake_up();
        }

        private void wake_up() {
            // Called for each trace of all sessions.
            if (!changed) {
                changed = true;
                LockSupport.unpark(thread);
            }
        }

        @Override
        public void run() {
            try (TraceConnection connection =
                         new TraceConnection(history, options.token(), fsm_server, this::wake_up)) {
                send(connection.hello());
                while (!ended) {
                    // Has to be reset before anything is read, so no change can be missed.
                    changed = false;
                    final String request = requests.poll();
                    if (request != null) {
                        pending_requests.addAndGet(-get_size(request));
                        final String response = connection.handle(request);
                        if (response != null)
                            send(response);
                    }
                    final String message = connection.next_message();
                    if (message != null)
                        send(message);
                    while (request == null && message == null && !changed && !ended)
                        LockSupport.park(this);
                }
            } catch (WebsocketNotConnectedException e) {
                // The client is gone
            } catch (RuntimeException e) {
                Log.exception("Trace server: Request failed", e);
                socket.close(CloseFrame.UNEXPECTED_CONDITION, "Internal error");
            } finally {
                clients.remove(this);
            }
        }

        private void send(@NotNull String message) {
            // The socket has an unlimited queue, but no notification.
            while (socket.outQueue.size() >= MAX_PENDING_MESSAGES && !ended)
                LockSupport.parkNanos(this, 1_000_000);
            socket.send(message);
        }
    }
}
