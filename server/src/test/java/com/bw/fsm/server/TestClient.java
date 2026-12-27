package com.bw.fsm.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.testng.Assert.*;

/**
 * Client of a trace server. Messages are only read from the socket if they are received by the test.
 */
final class TestClient implements AutoCloseable, WebSocket.Listener {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    /**
     * Added to the messages if the connection is closed.
     */
    private static final String CLOSED = "";

    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final StringBuilder parts = new StringBuilder();
    private final Deque<JsonNode> traces = new ArrayDeque<>();
    private final WebSocket socket;

    TestClient(TraceServer server) {
        this(server, null);
    }

    /**
     * The origin can't be set, as the HTTP client doesn't permit it.
     */
    TestClient(TraceServer server, String token) {
        final URI uri = URI.create("ws://127.0.0.1:" + server.get_address().getPort());
        socket = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(20)).buildAsync(uri, this).join();
        final JsonNode hello = receive();
        assertEquals(hello.get("type").textValue(), "hello");
        assertEquals(hello.get("loginRequired").booleanValue(), token != null);
    }

    /**
     * Accepts single and double quotes.
     */
    static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text.replace('\'', '"'));
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    @Override
    public void onOpen(WebSocket socket) {
        // Nothing is requested before the test needs it.
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
        parts.append(data);
        if (last) {
            messages.add(parts.toString());
            parts.setLength(0);
        } else {
            socket.request(1);
        }
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
        messages.add(CLOSED);
        return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable error) {
        messages.add(CLOSED);
    }

    private String receive_text() {
        socket.request(1);
        try {
            final String message = messages.poll(20, TimeUnit.SECONDS);
            assertNotNull(message, "No message");
            return message;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    JsonNode receive() {
        final String message = receive_text();
        assertNotEquals(message, CLOSED, "Connection is closed");
        try {
            return MAPPER.readTree(message);
        } catch (Exception e) {
            throw new IllegalStateException(message, e);
        }
    }

    void wait_for_close() {
        String message;
        do {
            message = receive_text();
        } while (!message.equals(CLOSED));
    }

    void send(String request) {
        socket.sendText(request, true).join();
    }

    void send(JsonNode request) {
        send(request.toString());
    }

    JsonNode request(JsonNode request) {
        send(request);
        return receive();
    }

    JsonNode request(String request) {
        return request(json(request));
    }

    /**
     * Skips all traces until one fits.
     */
    JsonNode wait_for_trace(int session, Predicate<JsonNode> fits) {
        while (true) {
            while (!traces.isEmpty()) {
                final JsonNode trace = traces.remove();
                if (trace.get("session").intValue() == session && fits.test(trace))
                    return trace;
            }
            receive().get("records").forEach(traces::add);
        }
    }

    JsonNode wait_for_trace(int session, String type) {
        return wait_for_trace(session, t -> t.get("type").textValue().equals(type));
    }

    @Override
    public void close() {
        socket.abort();
    }
}
