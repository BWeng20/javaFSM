package com.bw.fsm.websocket;

import com.bw.fsm.Event;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.Log;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.eventIoProcessor.RemoteAddress;
import com.bw.fsm.eventIoProcessor.RemoteEndpoint;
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
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Exchanges events with sessions of other programs, see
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

    /**
     * Host and port of this program.
     */
    private final @Nullable String server;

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
    public static WebSocketEndpoint start(WebSocketOptions options, FsmExecutor executor) throws IOException {
        final var endpoint = new WebSocketEndpoint(options, executor);
        executor.set_remote_endpoint(endpoint);
        return endpoint;
    }

    private WebSocketEndpoint(WebSocketOptions options, FsmExecutor executor) throws IOException {
        this.options = options;
        this.executor = executor;
        if (options.token() != null && options.token().isEmpty())
            throw new IllegalArgumentException("The token for events must not be empty");
        final InetSocketAddress address = options.address();
        if (address == null) {
            socket_server = null;
            server = null;
            return;
        }
        if (address.isUnresolved())
            throw new IOException("Unknown address " + address);
        if (options.token() == null && !address.getAddress().isLoopbackAddress())
            throw new IllegalArgumentException(
                    String.format("A token is needed to receive events by the address %s", address));
        socket_server = new Server(address);
        socket_server.start();
        try {
            socket_server.started.get(START_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            stop_server();
            Thread.currentThread().interrupt();
            throw new IOException("The start was interrupted", e);
        } catch (ExecutionException | TimeoutException e) {
            stop_server();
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
        server = host.toLowerCase(Locale.ROOT) + ":" + socket_server.getPort();
        Log.info("Events are received by %s%s", RemoteAddress.SCHEME, server);
    }

    /**
     * The used address, contains the real port if port 0 was specified. Null if no connections are accepted.
     */
    public @Nullable InetSocketAddress get_address() {
        return socket_server == null ? null
                : new InetSocketAddress(options.address().getAddress(), socket_server.getPort());
    }

    @Override
    public String get_location(int session_id) {
        return RemoteAddress.SCHEME + (server == null ? "" : server) + "/" + RemoteTarget.of_session(program, session_id);
    }

    @Override
    public boolean is_local(RemoteAddress address) {
        return address.target().name() == null ? program.equals(address.target().program())
                : Objects.equals(address.server(), server);
    }

    @Override
    public void send(RemoteAddress address, Event event, GlobalData global) throws IOException {
        final ObjectNode message = RemoteEvents.create_message(address.target(), event);
        final Consumer<String> on_failure = create_failure_handler(event, global);
        while (true) {
            final Peer peer = get_peer(address);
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

    private static Consumer<String> create_failure_handler(Event event, GlobalData global) {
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
     */
    private Peer get_peer(RemoteAddress address) throws IOException {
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
            final Client client = new Client(create_uri(address.server()), peer);
            peer.socket = client.getConnection();
            add(peer);
            client.connect();
            return peer;
        }
    }

    private static URI create_uri(String server) throws IOException {
        try {
            final URI uri = URI.create(RemoteAddress.SCHEME + server + "/");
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
    private void add(Peer peer) {
        peers.add(peer);
        if (watcher == null)
            watcher = Thread.ofVirtual().name("events_watcher").start(this::watch);
    }

    private void remove(Peer peer) {
        synchronized (peers) {
            peers.remove(peer);
        }
    }

    private List<Peer> get_peers() {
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
    private void fail(Peer peer, String reason) {
        try {
            peer.socket.send(EventConnection.create_failure(reason));
        } catch (WebsocketNotConnectedException e) {
            // The other program already closed it or was never connected.
        }
        finish(peer, reason);
        peer.socket.close(CloseFrame.POLICY_VALIDATION, "Illegal message or timeout");
    }

    /**
     * Informs the sessions about lost events after the end of a connection. Has no effect if it is called again.
     */
    private void finish(Peer peer, String reason) {
        remove(peer);
        final List<Consumer<String>> handlers;
        synchronized (peer.connection) {
            handlers = peer.connection.close();
        }
        final String message = peer.server == null ? reason : RemoteAddress.SCHEME + peer.server + ": " + reason;
        handlers.forEach(handler -> handler.accept(message));
    }

    private void handle_message(Peer peer, String text) {
        final EventConnection.Received received;
        try {
            if (peer.socket.outQueue.size() > MAX_PENDING_MESSAGES)
                throw new ProtocolException("The confirmations are not read");
            synchronized (peer.connection) {
                received = peer.connection.receive(text);
            }
        } catch (ProtocolException e) {
            fail(peer, e.getMessage());
            return;
        }
        if (received instanceof EventConnection.ReceivedEvent event) {
            final String error = deliver(event.target(), event.event());
            synchronized (peer.connection) {
                peer.connection.answer(event.id(), error);
            }
        } else if (received instanceof EventConnection.Failed failed) {
            failed.on_failure().accept(failed.message());
        }
        peer.flush();
    }

    /**
     * Adds a received event to the queue of the session. Returns the error or null.
     */
    private @Nullable String deliver(RemoteTarget target, Event event) {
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
            peer.socket.close(CloseFrame.GOING_AWAY);
        }
        stop_server();
    }

    /**
     * Returns true if events are not confirmed yet, or if confirmations for other programs are not sent yet.
     */
    private boolean is_busy() {
        for (Peer peer : get_peers()) {
            synchronized (peer.connection) {
                if (peer.connection.oldest_unconfirmed() != null || peer.socket.hasBufferedData())
                    return true;
            }
        }
        return false;
    }

    private void stop_server() {
        if (socket_server == null)
            return;
        try {
            socket_server.stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Draft create_draft() {
        return new Draft_6455(List.of(), EventConnection.MAX_MESSAGE_SIZE);
    }

    /**
     * A connection to another program.
     */
    private static final class Peer {

        /**
         * Host and port if this program opened the connection.
         */
        final @Nullable String server;

        /**
         * Synchronized by itself. The socket must not be closed and no handler must be called while it is locked.
         */
        final EventConnection connection;
        volatile WebSocketImpl socket;

        // Only used by the watcher
        private @Nullable Long oldest;
        private long since = System.nanoTime();

        Peer(@Nullable String server, EventConnection connection) {
            this.server = server;
            this.connection = connection;
        }

        /**
         * Sends all messages. This only adds them to the queue of the socket, so it never waits.
         */
        void flush() {
            synchronized (connection) {
                if (!socket.isOpen())
                    return;
                try {
                    for (String message = connection.next_message(); message != null; message = connection.next_message())
                        socket.send(message);
                } catch (WebsocketNotConnectedException e) {
                    // The end of the connection is reported separately.
                }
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

    private String get_end_reason(int code, String reason) {
        return reason != null && !reason.isEmpty() ? reason
                : String.format("The other program closed the connection (%d)", code);
    }

    /**
     * A connection that is opened by this program.
     */
    private final class Client extends WebSocketClient {

        private final Peer peer;

        Client(URI uri, Peer peer) {
            super(uri, create_draft(), Map.of(), (int) Math.min(options.timeout().toMillis(), Integer.MAX_VALUE));
            this.peer = peer;
            setDaemon(true);
            // Events are small and shall be sent immediately.
            setTcpNoDelay(true);
            setConnectionLostTimeout(PING_INTERVAL_S);
        }

        @Override
        public WebSocketImpl getConnection() {
            return (WebSocketImpl) super.getConnection();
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

        Server(InetSocketAddress address) {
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
            if (request.hasFieldValue("Origin") && !options.allowed_origins().contains(origin)) {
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
            final Peer peer = new Peer(null, EventConnection.accepted(program, options.token()));
            peer.socket = (WebSocketImpl) socket;
            socket.setAttachment(peer);
            synchronized (peers) {
                if (!closed)
                    add(peer);
            }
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
