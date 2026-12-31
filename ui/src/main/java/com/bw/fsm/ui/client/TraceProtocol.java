package com.bw.fsm.ui.client;

import com.bw.fsm.ui.sessions.FsmRun;
import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.TraceSession;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
     * The server closes the connection if a request is larger.
     */
    private static final int MAX_REQUEST_SIZE = 16 * 1024 * 1024;

    /**
     * Informed about responses of the server.
     */
    public interface Listener {
        /**
         * A command was rejected, e.g. because the session has already ended.
         */
        void commandFailed(@NotNull String message);

        /**
         * @param packages All packages of the server.
         */
        void packagesChanged(@NotNull List<PackageInfo> packages);

        /**
         * A run was started by this client.
         *
         * @param sessionId The started session, possibly it is not in the store yet.
         */
        void runStarted(int sessionId);

        /**
         * A package of this client was accepted.
         *
         * @param files The uploaded files.
         */
        default void packageUploaded(@NotNull String packageName, int version, @NotNull PackageFiles.Snapshot files) {
            // Only needed to show the files.
        }
    }

    private record Upload(@NotNull PackageFiles.Snapshot files, @NotNull Consumer<List<String>> resultListener) {
    }

    /**
     * The connection can't be used.
     */
    public static final class ProtocolException extends Exception {
        @Serial
        private static final long serialVersionUID = 1L;

        ProtocolException(@NotNull String message) {
            super(message);
        }
    }

    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final SessionStore store;
    private final String token;
    private final Consumer<String> sender;
    private final Listener listener;
    private final Set<Long> commandIds = new HashSet<>();
    private final Map<Long, Consumer<String>> evaluations = new HashMap<>();
    private final Map<Long, Upload> uploads = new HashMap<>();
    private final Set<Integer> requestedModels = new HashSet<>();
    private final Set<Integer> requestedRuns = new HashSet<>();

    /**
     * Initial data of the runs, the first map is for requests without a response. A run without data has no entry.
     */
    private final Map<Long, JsonNode> requestedData = new HashMap<>();
    private final Map<Integer, JsonNode> dataByRun = new HashMap<>();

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
    private boolean fsmServer;

    /**
     * @param store         Is updated by the messages.
     * @param token         Used if the server needs a login, can be empty.
     * @param sender        Sends a message to the server.
     */
    public TraceProtocol(@NotNull SessionStore store, @NotNull String token, @NotNull Consumer<String> sender,
                         @NotNull Listener listener) {
        this.store = store;
        this.token = token;
        this.sender = sender;
        this.listener = listener;
    }

    /**
     * Gets name and version of the server, empty before the first message.
     */
    public @NotNull String getProgram() {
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
     * Checks if FSMs can be uploaded and started.
     */
    public boolean isFsmServer() {
        return ready && fsmServer;
    }

    /**
     * Uploads a package as new version.
     *
     * @param resultListener Gets all errors, the list is empty if the package was accepted.
     * @throws IllegalArgumentException If the package is too large.
     */
    public void upload(@NotNull String packageName, @NotNull PackageFiles files,
                       @NotNull Consumer<List<String>> resultListener) {
        ObjectNode request = createRequest("upload");
        request.put("package", packageName);
        request.put("main", files.getMainName());
        ObjectNode contents = request.putObject("files");
        files.getContents().forEach(contents::put);
        checkReady();
        if (request.toString().getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_SIZE) {
            throw new IllegalArgumentException("The files are too large, only 16 MiB are possible");
        }
        uploads.put(send(request), new Upload(files.getSnapshot(), resultListener));
    }

    /**
     * Starts the newest version of a package.
     *
     * @param name Name of the run, so the same package can be used several times. Can be empty.
     * @param data JSON object with initial values for the data of the FSM or an empty text for none.
     * @throws IllegalArgumentException If the data is no valid JSON object.
     */
    public void startPackage(@NotNull String name, @NotNull String packageName, @NotNull String data) {
        JsonNode values = data.isBlank() ? null : parseData(data);
        if (values != null && !values.isObject()) {
            throw new IllegalArgumentException("The start data has to be a JSON object, e.g. {\"x\": 1}");
        }
        startPackage(name.isBlank() ? null : name.trim(), packageName, values);
    }

    private void startPackage(@Nullable String name, @NotNull String packageName, @Nullable JsonNode data) {
        ObjectNode request = createRequest("start");
        if (name != null) {
            request.put("name", name);
        }
        request.put("package", packageName);
        sendStart(request, data);
    }

    private void sendStart(@NotNull ObjectNode request, @Nullable JsonNode data) {
        if (data != null) {
            request.set("data", data);
        }
        sendCommand(request);
        if (data != null) {
            requestedData.put(request.path("id").asLong(), data);
        }
    }

    /**
     * Stops all sessions of a run.
     */
    public void stopRun(@NotNull FsmRun run) {
        ObjectNode request = createRequest("stop");
        request.put("run", run.id());
        sendCommand(request);
    }

    /**
     * Replaces a run by the newest version of its package. If the run was started by this client, the same data is used
     * again. A run that has already ended is only started again.
     */
    public void restartRun(@NotNull FsmRun run) {
        JsonNode data = dataByRun.get(run.id());
        if (store.isActive(run)) {
            ObjectNode request = createRequest("restart");
            request.put("run", run.id());
            sendStart(request, data);
        } else if (run.isKnown()) {
            startPackage(run.name(), run.packageName(), data);
        } else {
            throw new IllegalStateException("The package of this run is not known");
        }
    }

    /**
     * Requests the packages, also other clients can add some.
     */
    public void requestPackages() {
        if (isFsmServer()) {
            send(createRequest("packages"));
        }
    }

    /**
     * Has to be called if the connection is closed.
     */
    public void connectionClosed() {
        ready = false;
        List<Upload> waiting = List.copyOf(uploads.values());
        uploads.clear();
        waiting.forEach(upload -> upload.resultListener().accept(List.of("The connection was closed")));
    }

    /**
     * Sends an event to a session.
     *
     * @param data JSON or an empty text for none.
     * @throws IllegalArgumentException If the data is no valid JSON.
     */
    public void sendEvent(int sessionId, @NotNull String event, @NotNull String data) {
        ObjectNode request = createRequest("sendEvent");
        request.put("session", sessionId);
        request.put("event", event);
        if (!data.isBlank()) {
            request.set("data", parseData(data));
        }
        sendCommand(request);
    }

    private @NotNull JsonNode parseData(@NotNull String data) {
        try {
            return mapper.readTree(data);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The data is no valid JSON: " + e.getOriginalMessage(), e);
        }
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
    public void evaluate(int sessionId, @NotNull String expression, @NotNull Consumer<String> resultListener) {
        ObjectNode request = createRequest("evaluate");
        request.put("session", sessionId);
        request.put("expression", expression);
        checkReady();
        evaluations.put(send(request), resultListener);
    }

    private void sendCommand(@NotNull String name, int sessionId) {
        ObjectNode request = createRequest(name);
        request.put("session", sessionId);
        sendCommand(request);
    }

    private void sendCommand(@NotNull ObjectNode request) {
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
    public void handle(@NotNull String text) throws ProtocolException {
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
                    requestedRuns.clear();
                    store.replaceSessions(message.path("sessions"));
                    requestPackages();
                    requestRuns();
                }
            }
            case "model" -> store.setModel(message.path("session").asInt(), message.path("model"));
            case "traces" -> handleTraces(message);
            case "packages" -> {
                List<PackageInfo> packages = new ArrayList<>();
                for (JsonNode node : message.path("packages")) {
                    packages.add(new PackageInfo(node.path("name").asText(), node.path("version").asInt()));
                }
                listener.packagesChanged(packages);
            }
            case "uploaded" -> {
                requestPackages();
                Upload upload = uploads.get(id);
                if (upload != null) {
                    listener.packageUploaded(message.path("package").asText(), message.path("version").asInt(),
                            upload.files());
                }
                endUpload(id, List.of());
            }
            case "runs" -> store.addRuns(message.path("runs"));
            case "run" -> {
                commandIds.remove(id);
                JsonNode data = requestedData.remove(id);
                if (data != null) {
                    dataByRun.put(message.path("run").asInt(), data);
                }
                store.addRuns(List.of(message));
                listener.runStarted(message.path("session").asInt());
            }
            case "result" -> endEvaluation(id, message.path("value").toString());
            case "error" -> {
                // Models are possibly not available anymore, all others are needed.
                if (evaluations.containsKey(id)) {
                    endEvaluation(id, message.path("message").asText().trim());
                } else if (uploads.containsKey(id)) {
                    List<String> errors = new ArrayList<>();
                    message.path("errors").forEach(error -> errors.add(error.asText()));
                    endUpload(id, errors.isEmpty() ? List.of(message.path("message").asText()) : errors);
                } else if (commandIds.remove(id)) {
                    requestedData.remove(id);
                    listener.commandFailed(message.path("message").asText());
                } else if (id == -1 || id == loginId || id == snapshotId || id == subscribeId) {
                    throw new ProtocolException(message.path("message").asText());
                }
            }
            default -> {
                // Something new, not needed.
            }
        }
    }

    private void endEvaluation(long id, @NotNull String result) {
        Consumer<String> listener = evaluations.remove(id);
        if (listener != null) {
            listener.accept(result);
        }
    }

    private void endUpload(long id, @NotNull List<String> errors) {
        Upload upload = uploads.remove(id);
        if (upload != null) {
            upload.resultListener().accept(errors);
        }
    }

    /**
     * Requests packages and versions of runs that were started by other clients or before this client was connected.
     */
    private void requestRuns() {
        boolean isMissing = false;
        for (TraceSession session : store.getSessions()) {
            FsmRun run = session.getRun();
            isMissing |= run != null && !run.isKnown() && requestedRuns.add(run.id());
        }
        if (isMissing) {
            send(createRequest("runs"));
        }
    }

    private void handleHello(@NotNull JsonNode message) throws ProtocolException {
        int version = message.path("protocol").asInt();
        if (version != VERSION) {
            throw new ProtocolException("Protocol version " + version + " is not supported");
        }
        program = message.path("program").asText() + " " + message.path("version").asText();
        fsmServer = message.path("fsmServer").asBoolean();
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

    private void handleTraces(@NotNull JsonNode message) {
        JsonNode records = message.path("records");
        if (sequence < 0 || records.isEmpty()) {
            return;
        }
        if (message.path("lost").asBoolean() || records.get(0).path("sequence").asLong() != sequence + 1) {
            requestSnapshot();
        } else {
            sequence = records.get(records.size() - 1).path("sequence").asLong();
            store.addTraces(records);
            requestRuns();
        }
    }

    private void requestSnapshot() {
        sequence = -1;
        snapshotId = send(createRequest("snapshot"));
    }

    private @NotNull ObjectNode createRequest(@NotNull String name) {
        ObjectNode request = mapper.createObjectNode();
        request.put("id", ++lastRequestId);
        request.put("request", name);
        return request;
    }

    private long send(@NotNull ObjectNode request) {
        sender.accept(request.toString());
        return request.path("id").asLong();
    }
}
