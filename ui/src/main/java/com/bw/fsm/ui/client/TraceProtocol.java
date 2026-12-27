package com.bw.fsm.ui.client;

import com.bw.fsm.ui.sessions.SessionStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Client side of the trace protocol, see "doc/TraceProtocol.md" of rFSM.<br>
 * After the greeting of the server, the current sessions are requested. Then all following traces are used to update
 * them. Independent of the used connection.
 */
public final class TraceProtocol {

    private static final int VERSION = 1;

    /**
     * The connection can't be used.
     */
    public static final class ProtocolException extends Exception {
        private static final long serialVersionUID = 1L;

        ProtocolException(String message) {
            super(message);
        }
    }

    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final SessionStore store;
    private final String token;
    private final Consumer<String> sender;
    private final Consumer<String> errorListener;
    private final Set<Long> commandIds = new HashSet<>();
    private final Map<Long, Consumer<String>> evaluations = new HashMap<>();
    private final Set<Integer> requestedModels = new HashSet<>();

    private long lastRequestId;
    private long loginId = -1;
    private long snapshotId = -1;
    private long subscribeId = -1;

    /**
     * The last handled trace. -1 as long as traces have to be ignored.
     */
    private long sequence = -1;
    private long snapshotSequence;
    private String program = "";
    private boolean ready;

    /**
     * @param store         Is updated by the messages.
     * @param token         Used if the server needs a login, can be empty.
     * @param sender        Sends a message to the server.
     * @param errorListener Gets the reason if a session can't be controlled, e.g. because it has already ended.
     */
    public TraceProtocol(SessionStore store, String token, Consumer<String> sender, Consumer<String> errorListener) {
        this.store = store;
        this.token = token;
        this.sender = sender;
        this.errorListener = errorListener;
    }

    /**
     * Gets name and version of the server, empty before the first message.
     */
    public String getProgram() {
        return program;
    }

    /**
     * Checks if the sessions of this server are known. Before that, the store possibly contains sessions of another
     * server.
     */
    public boolean isReady() {
        return ready;
    }

    /**
     * Sends an event to a session.
     *
     * @param data JSON or an empty text for none.
     * @throws IllegalArgumentException If the data is no valid JSON.
     */
    public void sendEvent(int sessionId, String event, String data) {
        ObjectNode request = createRequest("sendEvent");
        request.put("session", sessionId);
        request.put("event", event);
        if (!data.isBlank()) {
            try {
                request.set("data", mapper.readTree(data));
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("The data is no valid JSON: " + e.getOriginalMessage(), e);
            }
        }
        sendCommand(request);
    }

    /**
     * Cancels a session and all sessions that were invoked by it.
     */
    public void cancelSession(int sessionId) {
        sendCommand("cancelSession", sessionId);
    }

    /**
     * Pauses a session after the current event.
     */
    public void pauseSession(int sessionId) {
        sendCommand("pauseSession", sessionId);
    }

    /**
     * Continues a paused session.
     */
    public void resumeSession(int sessionId) {
        sendCommand("resumeSession", sessionId);
    }

    /**
     * Lets a paused session handle one event.
     */
    public void stepSession(int sessionId) {
        sendCommand("stepSession", sessionId);
    }

    /**
     * Evaluates an expression in the datamodel of a session.
     *
     * @param resultListener Gets the result as JSON or the text of the error.
     */
    public void evaluate(int sessionId, String expression, Consumer<String> resultListener) {
        ObjectNode request = createRequest("evaluate");
        request.put("session", sessionId);
        request.put("expression", expression);
        checkReady();
        evaluations.put(send(request), resultListener);
    }

    private void sendCommand(String name, int sessionId) {
        ObjectNode request = createRequest(name);
        request.put("session", sessionId);
        sendCommand(request);
    }

    private void sendCommand(ObjectNode request) {
        checkReady();
        commandIds.add(send(request));
    }

    private void checkReady() {
        if (!ready) {
            throw new IllegalStateException("The sessions are not known yet");
        }
    }

    /**
     * Requests the model of a session if this was not done before.
     */
    public void requestModel(int sessionId) {
        if (sequence >= 0 && store.getSession(sessionId) != null && requestedModels.add(sessionId)) {
            ObjectNode request = createRequest("model");
            request.put("session", sessionId);
            send(request);
        }
    }

    /**
     * Handles a message of the server.
     *
     * @throws ProtocolException If the connection has to be closed.
     */
    public void handle(String text) throws ProtocolException {
        JsonNode message;
        try {
            message = mapper.readTree(text);
        } catch (JsonProcessingException e) {
            throw new ProtocolException("This is no trace server");
        }
        long id = message.path("id").asLong(-1);
        switch (message.path("type").asText()) {
            case "hello" -> handleHello(message);
            case "ok" -> {
                if (id == loginId) {
                    requestSnapshot();
                } else if (id == subscribeId) {
                    // All traces before this message belong to an older subscription.
                    sequence = snapshotSequence;
                } else {
                    commandIds.remove(id);
                }
            }
            case "snapshot" -> {
                if (id == snapshotId) {
                    snapshotSequence = message.path("sequence").asLong();
                    ObjectNode request = createRequest("subscribe");
                    request.put("after", snapshotSequence);
                    subscribeId = send(request);
                    requestedModels.clear();
                    ready = true;
                    store.replaceSessions(message.path("sessions"));
                }
            }
            case "model" -> store.setModel(message.path("session").asInt(), message.path("model"));
            case "traces" -> handleTraces(message);
            case "result" -> endEvaluation(id, message.path("value").toString());
            case "error" -> {
                // Models are possibly not available anymore, all others are needed.
                if (evaluations.containsKey(id)) {
                    endEvaluation(id, message.path("message").asText().trim());
                } else if (commandIds.remove(id)) {
                    errorListener.accept(message.path("message").asText());
                } else if (id == -1 || id == loginId || id == snapshotId || id == subscribeId) {
                    throw new ProtocolException(message.path("message").asText());
                }
            }
            default -> {
                // Something new, not needed.
            }
        }
    }

    private void endEvaluation(long id, String result) {
        Consumer<String> listener = evaluations.remove(id);
        if (listener != null) {
            listener.accept(result);
        }
    }

    private void handleHello(JsonNode message) throws ProtocolException {
        int version = message.path("protocol").asInt();
        if (version != VERSION) {
            throw new ProtocolException("Protocol version " + version + " is not supported");
        }
        program = message.path("program").asText() + " " + message.path("version").asText();
        if (!message.path("loginRequired").asBoolean()) {
            requestSnapshot();
        } else if (token.isEmpty()) {
            throw new ProtocolException("The server needs a token");
        } else {
            ObjectNode request = createRequest("login");
            request.put("token", token);
            loginId = send(request);
        }
    }

    private void handleTraces(JsonNode message) {
        JsonNode records = message.path("records");
        if (sequence < 0 || records.isEmpty()) {
            return;
        }
        if (message.path("lost").asBoolean() || records.get(0).path("sequence").asLong() != sequence + 1) {
            requestSnapshot();
        } else {
            sequence = records.get(records.size() - 1).path("sequence").asLong();
            store.addTraces(records);
        }
    }

    private void requestSnapshot() {
        sequence = -1;
        snapshotId = send(createRequest("snapshot"));
    }

    private ObjectNode createRequest(String name) {
        ObjectNode request = mapper.createObjectNode();
        request.put("id", ++lastRequestId);
        request.put("request", name);
        return request;
    }

    private long send(ObjectNode request) {
        sender.accept(request.toString());
        return request.path("id").asLong();
    }
}
