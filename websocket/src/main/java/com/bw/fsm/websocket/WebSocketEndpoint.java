package com.bw.fsm.websocket;

import com.bw.fsm.AccessLimits;
import com.bw.fsm.Event;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.Log;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.eventIoProcessor.RemoteAddress;
import com.bw.fsm.eventIoProcessor.RemoteEndpoint;
import com.bw.fsm.eventIoProcessor.RemoteServer;
import com.bw.fsm.eventIoProcessor.RemoteTarget;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.java_websocket.WebSocket;
import org.java_websocket.WebSocketImpl;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.exceptions.InvalidDataException;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.handshake.ServerHandshake;
import org.java_websocket.handshake.ServerHandshakeBuilder;
import org.java_websocket.server.WebSocketServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * Exchanges events with sessions of other programs by WebSocket or by domain sockets, see
 * <a href="https://github.com/BWeng20/ruFSM/blob/main/doc/EventProtocol.md">Event Protocol</a>.
 */
public final class WebSocketEndpoint implements RemoteEndpoint {

    /**
     * Limit for accepted and also for opened connections.
     */
    private static final int MAX_CONNECTIONS = 100;

    /**
     * Maximal number of messages in the queue of the socket. More are only possible if the other program sends events, but
     * doesn't read the confirmations.
     */
    private static final int MAX_PENDING_MESSAGES = 10_000;

    /**
     * Silent connections are checked with this interval.
     */
    private static final int PING_INTERVAL_S = 30;

    private static final long START_TIMEOUT_MS = 10_000;

    /**
     * Maximal time to deliver the last events at the end of the program.
     */
    private static final long SHUTDOWN_TIMEOUT_MS = 2_000;

    /**
     * Random identification of this program. Session ids start again with each program start, so they are not enough to
     * identify a session.
     */
    private final String program = EventConnection.random_text(8);
    private final WebSocketOptions options;
    private final FsmExecutor executor;
    private final @Nullable Server socket_server;
    private final @Nullable ServerSocketChannel domain_server;

    /**
     * The addresses of this program. The first one is used as location of the sessions.
     */
    private final List<RemoteServer> servers = new ArrayList<>();

    /**
     * All connections. Synchronized by itself, the lock has to be requested before the lock of a connection.
     */
    private final List<Peer> peers = new ArrayList<>();
    private boolean closed = false;
    private @Nullable Thread watcher;

    /**
     * Starts to receive events if the options contain an address. All sessions that are started later by the executor can
     * exchange events with other programs. {@link FsmExecutor#shutdown()} ends the endpoint.
     */
    public static @NotNull WebSocketEndpoint start(@NotNull WebSocketOptions options, @NotNull FsmExecutor executor)
            throws IOException {
        final var endpoint = new WebSocketEndpoint(options, executor);
        executor.set_remote_endpoint(endpoint);
        return endpoint;
    }

    private WebSocketEndpoint(@NotNull WebSocketOptions options, @NotNull FsmExecutor executor) throws IOException {
        this.options = options;
        this.executor = executor;
        if (options.token() != null && options.token().isEmpty())
            throw new IllegalArgumentException("The token for events must not be empty");
        socket_server = options.address() == null ? null : start_server(options.address());
        try {
            domain_server = options.socket_path() == null ? null : start_domain_server(options.socket_path());
        } catch (IOException | RuntimeException e) {
            stop_server();
            throw e;
        }
        for (RemoteServer server : servers)
            Log.info("Events are received by %s/", server);
    }

    private @NotNull Server start_server(@NotNull InetSocketAddress address) throws IOException {
        if (address.isUnresolved())
            throw new IOException("Unknown address " + address);
        if (options.token() == null && !address.getAddress().isLoopbackAddress())
            throw new IllegalArgumentException(
                    String.format("A token is needed to receive events by the address %s", address));
        final Server socket_server = new Server(address);
        socket_server.start();
        try {
            socket_server.started.get(START_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            stop(socket_server);
            Thread.currentThread().interrupt();
            throw new IOException("The start was interrupted", e);
        } catch (ExecutionException | TimeoutException e) {
            stop(socket_server);
            final Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IOException(String.format("Can't receive events by %s: %s", address, cause.getMessage()), cause);
        }
        String host = options.host();
        if (host == null) {
            host = address.getAddress().getHostAddress();
            if (address.getAddress() instanceof Inet6Address)
                host = "[" + host + "]";
        }
        // Same format as in received addresses.
        servers.add(RemoteServer.tcp(host.toLowerCase(Locale.ROOT) + ":" + socket_server.getPort()));
        return socket_server;
    }

    private @NotNull ServerSocketChannel start_domain_server(@NotNull Path path) throws IOException {
        final ServerSocketChannel server;
        try {
            server = DomainSocket.bind(path);
        } catch (IOException e) {
            throw new IOException(String.format("Can't receive events by '%s': %s", path, e.getMessage()), e);
        }
        servers.add(RemoteServer.unix(path));
        final Thread thread = new Thread(() -> accept_local_programs(server), "events_accept");
        thread.setDaemon(true);
        thread.start();
        return server;
    }

    /**
     * Accepts connections by the domain socket until it is closed.
     */
    private void accept_local_programs(@NotNull ServerSocketChannel server) {
        while (server.isOpen()) {
            try {
                final SocketChannel channel = server.accept();
                if (get_peers().stream().filter(p -> p.server == null && p.transport instanceof DomainSocket).count()
                        >= MAX_CONNECTIONS) {
                    Log.warn("Too many connections for events");
                    channel.close();
                    continue;
                }
                final DomainSocket socket = new DomainSocket(channel);
                start(socket, accept(socket));
            } catch (ClosedChannelException e) {
                // The end of the endpoint
                return;
            } catch (IOException e) {
                Log.warn("Can't accept a connection for events: %s", e.getMessage());
                LockSupport.parkNanos(100_000_000);
            }
        }
    }

    private void start(@NotNull DomainSocket socket, @NotNull Peer peer) {
        socket.start(message -> handle_message(peer, message), reason -> fail(peer, reason));
        peer.flush();
        // Possibly the endpoint was closed or the time was over in the meantime.
        if (!get_peers().contains(peer))
            socket.close(CloseFrame.GOING_AWAY, "The connection is not needed anymore");
    }

    /**
     * Adds a connection that was opened by another program.
     */
    private @NotNull Peer accept(@NotNull Transport transport) {
        final Peer peer = new Peer(null, EventConnection.accepted(program, options.token()));
        peer.transport = transport;
        synchronized (peers) {
            if (!closed)
                add(peer);
        }
        return peer;
    }

    /**
     * The used address, contains the real port if port 0 was specified. Null if no connections are accepted.
     */
    public @Nullable InetSocketAddress get_address() {
        return socket_server == null ? null
                : new InetSocketAddress(options.address().getAddress(), socket_server.getPort());
    }

    @Override
    public @NotNull String get_location(int session_id) {
        return new RemoteAddress(servers.isEmpty() ? null : servers.getFirst(),
                RemoteTarget.of_session(program, session_id)).toString();
    }

    @Override
    public boolean is_local(@NotNull RemoteAddress address) {
        return address.target().name() == null ? program.equals(address.target().program())
                : servers.contains(address.server());
    }

    @Override
    public void send(@NotNull RemoteAddress address, @NotNull Event event, @NotNull GlobalData global)
            throws IOException {
        final ObjectNode message = RemoteEvents.create_message(address.target(), event);
        final Consumer<String> on_failure = create_failure_handler(event, global);
        while (true) {
            final Peer peer = get_peer(address, global.executor.get_access_limits());
            final boolean added;
            synchronized (peer.connection) {
                added = peer.connection.send(message, on_failure);
            }
            if (added) {
                peer.flush();
                return;
            }
            // The connection ended in the meantime.
            remove(peer);
        }
    }

    private static @NotNull Consumer<String> create_failure_handler(@NotNull Event event, @NotNull GlobalData global) {
        final Event error = Event.error_communication(event);
        final String name = event.name;
        return reason -> {
            Log.warn("Event '%s' was possibly not delivered: %s", name, reason);
            if (global.executor.has_session(global.session_id)) {
                global.enqueue_internal(error);
                global.wake_up();
            }
        };
    }

    /**
     * Gets the connection to use for an address, a new one is opened if needed.
     *
     * @param limits Not used for connected programs that are addressed by their identification, so answers are always
     *               possible.
     */
    private @NotNull Peer get_peer(@NotNull RemoteAddress address, @NotNull AccessLimits limits) throws IOException {
        synchronized (peers) {
            if (closed)
                throw new IOException("The program ends");
            if (address.target().program() != null) {
                // Use the connection of the other program, possibly it can't be reached otherwise.
                for (Peer peer : peers) {
                    synchronized (peer.connection) {
                        if (address.target().program().equals(peer.connection.peer()))
                            return peer;
                    }
                }
            }
            if (address.server() == null)
                throw new IOException("The program is not connected anymore");
            limits.check_event_target(address.server());
            int count = 0;
            for (Peer peer : peers) {
                if (address.server().equals(peer.server))
                    return peer;
                if (peer.server != null)
                    ++count;
            }
            if (count >= MAX_CONNECTIONS)
                throw new IOException("Too many connections");
            final Peer peer = new Peer(address.server(), EventConnection.opened(program, options.token()));
            if (address.server().is_unix()) {
                add(peer);
                Thread.ofVirtual().name("events_connect").start(() -> connect(peer));
            } else {
                final Client client = new Client(create_uri(address.server()), peer);
                peer.transport = new SocketTransport((WebSocketImpl) client.getConnection());
                add(peer);
                client.connect();
            }
            return peer;
        }
    }

    /**
     * Connects to a domain socket.
     */
    private void connect(@NotNull Peer peer) {
        try {
            final DomainSocket socket = new DomainSocket(DomainSocket.connect(Path.of(peer.server.name())));
            peer.transport = socket;
            start(socket, peer);
        } catch (IOException | RuntimeException e) {
            finish(peer, e.getMessage());
        }
    }

    private static @NotNull URI create_uri(@NotNull RemoteServer server) throws IOException {
        try {
            final URI uri = URI.create(server + "/");
            // Java doesn't support all names, e.g. with "_".
            if (uri.getHost() != null)
                return uri;
        } catch (IllegalArgumentException e) {
            // Reported below
        }
        throw new IOException(String.format("The host of '%s' is not supported", server));
    }

    /**
     * The peers have to be locked.
     */
    private void add(@NotNull Peer peer) {
        peers.add(peer);
        if (watcher == null)
            watcher = Thread.ofVirtual().name("events_watcher").start(this::watch);
    }

    private void remove(@NotNull Peer peer) {
        synchronized (peers) {
            peers.remove(peer);
        }
    }

    private @NotNull List<Peer> get_peers() {
        synchronized (peers) {
            return List.copyOf(peers);
        }
    }

    /**
     * Ends connections if the other program doesn't log in or doesn't confirm events in time.
     */
    private void watch() {
        try {
            while (true) {
                Thread.sleep(Math.max(1, options.timeout().toMillis() / 10));
                for (Peer peer : get_peers()) {
                    final String reason = peer.check(options.timeout().toNanos());
                    if (reason != null)
                        fail(peer, reason);
                }
            }
        } catch (InterruptedException e) {
            // The end of the endpoint
        }
    }

    /**
     * Informs the other program, closes the connection and informs the sessions about lost events.
     */
    private void fail(@NotNull Peer peer, @Nullable String reason) {
        // Has no effect if the other program already closed it or was never connected.
        peer.transport.send(EventConnection.create_failure(reason));
        finish(peer, reason);
        peer.transport.close(CloseFrame.POLICY_VALIDATION, "Illegal message or timeout");
    }

    /**
     * Informs the sessions about lost events after the end of a connection. Has no effect if it is called again.
     */
    private void finish(@NotNull Peer peer, @Nullable String reason) {
        remove(peer);
        final List<Consumer<String>> handlers;
        synchronized (peer.connection) {
            handlers = peer.connection.close();
        }
        final String message = peer.server == null ? reason : peer.server + "/: " + reason;
        handlers.forEach(handler -> handler.accept(message));
    }

    private void handle_message(@NotNull Peer peer, @NotNull String text) {
        final EventConnection.Received received;
        try {
            if (peer.transport.get_pending() > MAX_PENDING_MESSAGES)
                throw new ProtocolException("The confirmations are not read");
            synchronized (peer.connection) {
                received = peer.connection.receive(text);
            }
        } catch (ProtocolException e) {
            fail(peer, e.getMessage());
            return;
        }
        if (received instanceof EventConnection.ReceivedEvent(long id, RemoteTarget target, Event event)) {
            final String error = deliver(target, event);
            synchronized (peer.connection) {
                peer.connection.answer(id, error);
            }
        } else if (received instanceof EventConnection.Failed(Consumer<String> on_failure, String message)) {
            on_failure.accept(message);
        }
        peer.flush();
    }

    /**
     * Adds a received event to the queue of the session. Returns the error or null.
     */
    private @Nullable String deliver(@NotNull RemoteTarget target, @NotNull Event event) {
        final long session;
        if (target.name() == null) {
            if (!program.equals(target.program()))
                return "The program was started again, the session is gone";
            session = target.session();
        } else {
            try {
                session = executor.get_session_by_name(target.name());
            } catch (IOException e) {
                return e.getMessage();
            }
        }
        return session <= Integer.MAX_VALUE && executor.send_to_session((int) session, event) ? null
                : String.format("The session '%s' doesn't exist", target);
    }

    @Override
    public void shutdown() {
        final long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_TIMEOUT_MS);
        try {
            while (is_busy() && System.nanoTime() < end)
                Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        final List<Peer> remaining;
        synchronized (peers) {
            closed = true;
            remaining = List.copyOf(peers);
            peers.clear();
            if (watcher != null)
                watcher.interrupt();
        }
        for (Peer peer : remaining) {
            synchronized (peer.connection) {
                peer.connection.close();
            }
            peer.transport.close(CloseFrame.GOING_AWAY, "The program ends");
        }
        stop_server();
    }

    /**
     * Returns true if events are not confirmed yet, or if confirmations for other programs are not sent yet.
     */
    private boolean is_busy() {
        for (Peer peer : get_peers()) {
            synchronized (peer.connection) {
                if (peer.connection.oldest_unconfirmed() != null || peer.transport.get_pending() > 0)
                    return true;
            }
        }
        return false;
    }

    private void stop_server() {
        if (domain_server != null) {
            try {
                domain_server.close();
                Files.deleteIfExists(options.socket_path());
            } catch (IOException e) {
                Log.warn("Can't remove '%s': %s", options.socket_path(), e.getMessage());
            }
        }
        if (socket_server != null)
            stop(socket_server);
    }

    private static void stop(@NotNull Server server) {
        try {
            server.stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static @NotNull Draft create_draft() {
        return new Draft_6455(List.of(), EventConnection.MAX_MESSAGE_SIZE);
    }

    /**
     * Used until the connection is established.
     */
    private static final Transport NO_TRANSPORT = new Transport() {
        @Override
        public void send(@NotNull String message) {
        }

        @Override
        public boolean is_open() {
            return false;
        }

        @Override
        public int get_pending() {
            return 0;
        }

        @Override
        public void close(int code, @NotNull String reason) {
        }
    };

    /**
     * Sends messages by a WebSocket.
     */
    private record SocketTransport(@NotNull WebSocketImpl socket) implements Transport {

        @Override
        public void send(@NotNull String message) {
            try {
                socket.send(message);
            } catch (WebsocketNotConnectedException e) {
                // The end of the connection is reported separately.
            }
        }

        @Override
        public boolean is_open() {
            return socket.isOpen();
        }

        @Override
        public int get_pending() {
            return socket.outQueue.size();
        }

        @Override
        public void close(int code, @NotNull String reason) {
            socket.close(code, reason);
        }
    }

    /**
     * A connection to another program.
     */
    private static final class Peer {

        /**
         * Set if this program opened the connection.
         */
        final @Nullable RemoteServer server;

        /**
         * Synchronized by itself. The transport must not be closed and no handler must be called while it is locked.
         */
        final EventConnection connection;
        volatile Transport transport = NO_TRANSPORT;

        // Only used by the watcher
        private @Nullable Long oldest;
        private long since = System.nanoTime();

        Peer(@Nullable RemoteServer server, @NotNull EventConnection connection) {
            this.server = server;
            this.connection = connection;
        }

        /**
         * Sends all messages. This only adds them to the queue of the transport, so it never waits.
         */
        void flush() {
            synchronized (connection) {
                if (!transport.is_open())
                    return;
                for (String message = connection.next_message(); message != null; message = connection.next_message())
                    transport.send(message);
            }
        }

        /**
         * Returns the reason if the other program needs too much time.
         */
        @Nullable String check(long timeout_ns) {
            final boolean is_open;
            final Long current;
            synchronized (connection) {
                is_open = connection.is_open();
                current = connection.oldest_unconfirmed();
            }
            final boolean is_late = System.nanoTime() - since > timeout_ns;
            if (!is_open)
                return is_late ? "The connection was not established in time" : null;
            if (current == null || !current.equals(oldest)) {
                oldest = current;
                since = System.nanoTime();
                return null;
            }
            return is_late ? "The events are not confirmed in time" : null;
        }
    }

    private @NotNull String get_end_reason(int code, @Nullable String reason) {
        return reason != null && !reason.isEmpty() ? reason
                : String.format("The other program closed the connection (%d)", code);
    }

    /**
     * A connection that is opened by this program.
     */
    private final class Client extends WebSocketClient {

        private final Peer peer;

        Client(@NotNull URI uri, @NotNull Peer peer) {
            super(uri, create_draft(), Map.of(), (int) Math.min(options.timeout().toMillis(), Integer.MAX_VALUE));
            this.peer = peer;
            setDaemon(true);
            // Events are small and shall be sent immediately.
            setTcpNoDelay(true);
            setConnectionLostTimeout(PING_INTERVAL_S);
        }

        @Override
        public void onOpen(ServerHandshake handshake) {
            // The other program sends the first message.
        }

        @Override
        public void onMessage(String message) {
            handle_message(peer, message);
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
            finish(peer, get_end_reason(code, reason));
        }

        @Override
        public void onError(Exception error) {
            // Errors are always followed by the end of the connection.
        }
    }

    /**
     * Accepts connections of other programs.
     */
    private final class Server extends WebSocketServer {

        final CompletableFuture<Void> started = new CompletableFuture<>();

        Server(@NotNull InetSocketAddress address) {
            super(address, 1, List.of(create_draft()));
            setWebSocketFactory(new ServerSocketFactory());
            setDaemon(true);
            setTcpNoDelay(true);
            setConnectionLostTimeout(PING_INTERVAL_S);
            // On Windows several programs could use the same port, all others need it for a fast restart.
            setReuseAddr(!System.getProperty("os.name", "").startsWith("Windows"));
        }

        @Override
        public ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(WebSocket socket, Draft draft, ClientHandshake request)
                throws InvalidDataException {
            // Only browsers send the origin.
            final String origin = request.getFieldValue("Origin");
            if (request.hasFieldValue("Origin") && !options.is_allowed_origin(origin)) {
                Log.warn("Rejected a connection for events with origin '%s'", origin);
                throw new InvalidDataException(CloseFrame.POLICY_VALIDATION, "Origin is not allowed");
            }
            if (getConnections().size() >= MAX_CONNECTIONS) {
                Log.warn("Too many connections for events");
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
            final Peer peer = accept(new SocketTransport((WebSocketImpl) socket));
            socket.setAttachment(peer);
            peer.flush();
        }

        @Override
        public void onMessage(WebSocket socket, String message) {
            handle_message(socket.getAttachment(), message);
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
            final Peer peer = socket.getAttachment();
            if (peer != null)
                finish(peer, get_end_reason(code, reason));
        }

        @Override
        public void onError(@Nullable WebSocket socket, Exception error) {
            // Errors of a connection are always followed by its end.
            if (socket == null && !started.completeExceptionally(error))
                Log.error("Can't receive events: %s", error);
        }
    }
}
