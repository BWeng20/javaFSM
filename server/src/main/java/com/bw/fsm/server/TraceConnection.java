package com.bw.fsm.server;

import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.FsmPackage;
import com.bw.fsm.FsmServer;
import com.bw.fsm.FsmServer.RunInfo;
import com.bw.fsm.ParamPair;
import com.bw.fsm.RequestException;
import com.bw.fsm.datamodel.Json;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * State of the connection to a single client. Implements the "Trace Protocol", but doesn't depend on the kind of
 * transport.<br>
 * All methods have to be called by the same thread or synchronized.
 */
public final class TraceConnection implements AutoCloseable {

    /**
     * Changed if the protocol gets incompatible.
     */
    public static final int PROTOCOL_VERSION = 1;

    /**
     * Maximal number of traces in a single message.
     */
    private static final int MAX_TRACES_PER_MESSAGE = 500;

    private final TraceHistory history;
    private final @Nullable String token;
    private final @Nullable FsmServer fsm_server;
    private final Runnable result_listener;
    private boolean logged_in;

    /**
     * The last sent trace or -1 if the client has no subscription.
     */
    private long position = -1;

    /**
     * Responses that were not available immediately.
     */
    private final Queue<String> results = new ConcurrentLinkedQueue<>();

    /**
     * Handles the requests for the {@link FsmServer} one after the other. Created if needed.
     */
    private ExecutorService server_requests;

    /**
     * @param token           If set, the client has to log in with this token.
     * @param fsm_server      Used to upload and start packages.
     * @param result_listener Called if {@link #next_message()} possibly returns a new message, by any thread.
     */
    public TraceConnection(@NotNull TraceHistory history, @Nullable String token, @Nullable FsmServer fsm_server,
                           @NotNull Runnable result_listener) {
        this.history = history;
        this.token = token;
        this.fsm_server = fsm_server;
        this.result_listener = result_listener;
        this.logged_in = token == null;
        history.add_listener(result_listener);
    }

    /**
     * Has to be called if the client is gone. Sessions that are paused by the client continue.
     */
    @Override
    public void close() {
        history.remove_listener(result_listener);
        history.release_sessions(this);
        if (server_requests != null)
            server_requests.shutdown();
    }

    private static @NotNull ObjectNode create_message(@NotNull String type) {
        return JsonNodeFactory.instance.objectNode().put("type", type);
    }

    private static @NotNull ObjectNode create_error(@Nullable String message, @NotNull List<String> errors) {
        final ObjectNode error = create_message("error").put("message", message);
        if (!errors.isEmpty()) {
            final ArrayNode list = error.putArray("errors");
            errors.forEach(list::add);
        }
        return error;
    }

    private static @NotNull String to_text(@NotNull ObjectNode message, @Nullable JsonNode id) {
        if (id != null)
            message.set("id", id);
        return JsonTool.to_text(message);
    }

    /**
     * The first message, has to be sent without a request.
     */
    public @NotNull String hello() {
        final String version = TraceConnection.class.getPackage().getImplementationVersion();
        return to_text(create_message("hello")
                .put("protocol", PROTOCOL_VERSION)
                .put("program", "javaFSM")
                .put("version", version == null ? "development" : version)
                .put("loginRequired", !logged_in)
                .put("fsmServer", fsm_server != null), null);
    }

    /**
     * Handles a request and returns the response.
     *
     * @return null if the response is not available yet, see {@link #next_message()}.
     */
    public @Nullable String handle(@NotNull String text) {
        JsonNode id = null;
        try {
            final JsonNode request = JsonTool.parse(text);
            if (!request.isObject())
                throw new RequestException("Illegal request: Not an object");
            if (request.hasNonNull("id")) {
                get_long(request, "id", Long.MAX_VALUE);
                id = request.get("id");
            }
            final ObjectNode response = handle(request, id);
            return response == null ? null : to_text(response, id);
        } catch (RequestException e) {
            return to_text(create_error(e.getMessage(), e.get_errors()), id);
        }
    }

    private @Nullable ObjectNode handle(@NotNull JsonNode request, @Nullable JsonNode id) throws RequestException {
        final String type = get_text(request, "request");
        if (type.equals("login")) {
            final String client_token = get_text(request, "token");
            logged_in = token == null || is_same_token(token, client_token);
            if (!logged_in) {
                position = -1;
                throw new RequestException("Wrong token");
            }
            return create_message("ok");
        }
        if (!logged_in)
            throw new RequestException("Login required");
        switch (type) {
            case "snapshot" -> {
                final TraceHistory.Snapshot snapshot = history.get_snapshot();
                final ObjectNode response = create_message("snapshot").put("sequence", snapshot.sequence());
                response.set("sessions", snapshot.sessions());
                return response;
            }
            case "model" -> {
                final int session = get_int(request, "session");
                final ObjectNode response = create_message("model").put("session", session);
                response.set("model", history.get_model(session));
                return response;
            }
            case "subscribe" -> {
                final long after = request.has("after") ? get_long(request, "after", Long.MAX_VALUE) : 0;
                if (after > history.get_last_sequence()) {
                    // E.g. the number of another run of the program.
                    throw new RequestException("Unknown sequence " + after);
                }
                position = after;
            }
            case "unsubscribe" -> position = -1;
            case "sendEvent" -> history.send_event(get_int(request, "session"), create_event(request));
            case "cancelSession" -> history.cancel_session(get_int(request, "session"));
            case "pauseSession" -> history.pause_session(get_int(request, "session"), this);
            case "resumeSession" -> history.resume_session(get_int(request, "session"));
            case "stepSession" -> history.step_session(get_int(request, "session"));
            case "evaluate" -> {
                history.evaluate(get_int(request, "session"), get_text(request, "expression"),
                        data -> add_result(create_result(data), id));
                return null;
            }
            case "upload", "packages", "runs", "start", "stop", "restart" -> {
                use_server(type, request, id);
                return null;
            }
            default -> throw new RequestException(String.format("Illegal request: Unknown request '%s'", type));
        }
        return create_message("ok");
    }

    private static @NotNull ObjectNode create_result(@NotNull Data data) {
        if (data instanceof Data.Error)
            return create_error(data.toString(), List.of());
        final ObjectNode result = create_message("result");
        result.set("value", JsonTool.from_data(data));
        return result;
    }

    private void add_result(@NotNull ObjectNode message, @Nullable JsonNode id) {
        results.add(to_text(message, id));
        result_listener.run();
    }

    /**
     * Reading documents and waiting for the end of a run needs some time, so it's done by another thread.
     */
    private void use_server(@NotNull String type, @NotNull JsonNode request, @Nullable JsonNode id)
            throws RequestException {
        if (fsm_server == null)
            throw new RequestException("This program can't start uploaded FSMs");
        if (server_requests == null) {
            server_requests = Executors.newSingleThreadExecutor(
                    Thread.ofPlatform().daemon().name("trace_requests").factory());
        }
        server_requests.execute(() -> {
            ObjectNode response;
            try {
                response = handle_server_request(fsm_server, type, request);
            } catch (RequestException e) {
                response = create_error(e.getMessage(), e.get_errors());
            } catch (Exception | StackOverflowError e) {
                response = create_error("Internal error: " + e, List.of());
            }
            add_result(response, id);
        });
    }

    private static @NotNull ObjectNode handle_server_request(@NotNull FsmServer server, @NotNull String type,
                                                             @NotNull JsonNode request)
            throws RequestException {
        return switch (type) {
            case "upload" -> {
                final String name = get_text(request, "package");
                final FsmPackage content;
                try {
                    content = new FsmPackage(get_text(request, "main"), get_files(request));
                } catch (IllegalArgumentException e) {
                    throw new RequestException(String.format("Package '%s' was rejected", name), List.of(e.getMessage()));
                }
                yield create_message("uploaded").put("package", name).put("version", server.upload(name, content));
            }
            case "packages" -> {
                final ObjectNode response = create_message("packages");
                final ArrayNode packages = response.putArray("packages");
                for (FsmServer.PackageInfo info : server.get_packages())
                    packages.addObject().put("name", info.name()).put("version", info.version());
                yield response;
            }
            case "runs" -> {
                final ObjectNode response = create_message("runs");
                final ArrayNode runs = response.putArray("runs");
                for (RunInfo info : server.get_runs())
                    add_run(runs.addObject(), info);
                yield response;
            }
            case "start" -> add_run(create_message("run"),
                    server.start(request.hasNonNull("name") ? get_text(request, "name") : null,
                            get_text(request, "package"), get_version(request), get_parameters(request)));
            case "restart" -> add_run(create_message("run"),
                    server.restart(get_int(request, "run"), get_version(request), get_parameters(request)));
            case "stop" -> {
                server.stop(get_int(request, "run"));
                yield create_message("ok");
            }
            default -> throw new IllegalArgumentException(type);
        };
    }

    private static @NotNull ObjectNode add_run(@NotNull ObjectNode node, @NotNull RunInfo info) {
        node.put("run", info.run());
        if (info.name() != null)
            node.put("name", info.name());
        return node.put("package", info.package_name()).put("version", info.version())
                .put("session", info.session()).put("phase", info.phase().name());
    }

    private static @NotNull RequestException illegal_member(@NotNull String name, @NotNull String expected) {
        return new RequestException(String.format("Illegal request: '%s' has to be %s", name, expected));
    }

    private static @NotNull String get_text(@NotNull JsonNode request, @NotNull String name) throws RequestException {
        final JsonNode value = request.path(name);
        if (!value.isTextual())
            throw illegal_member(name, "a text");
        return value.textValue();
    }

    private static long get_long(@NotNull JsonNode request, @NotNull String name, long max) throws RequestException {
        final JsonNode value = request.path(name);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0 || value.longValue() > max)
            throw illegal_member(name, "a number, starting with 0");
        return value.longValue();
    }

    private static int get_int(@NotNull JsonNode request, @NotNull String name) throws RequestException {
        return (int) get_long(request, name, Integer.MAX_VALUE);
    }

    private static @Nullable Integer get_version(@NotNull JsonNode request) throws RequestException {
        return request.path("version").isNull() || !request.has("version") ? null : get_int(request, "version");
    }

    private static @NotNull Map<String, String> get_files(@NotNull JsonNode request) throws RequestException {
        final JsonNode files = request.path("files");
        if (!files.isObject())
            throw illegal_member("files", "an object");
        final Map<String, String> contents = new LinkedHashMap<>();
        for (var file : files.properties()) {
            if (!file.getValue().isTextual())
                throw illegal_member("files", "an object with texts");
            contents.put(file.getKey(), file.getValue().textValue());
        }
        return contents;
    }

    private static @NotNull List<ParamPair> get_parameters(@NotNull JsonNode request) throws RequestException {
        final List<ParamPair> parameters = new ArrayList<>();
        final JsonNode data = request.path("data");
        if (data.isObject()) {
            for (var parameter : data.properties())
                parameters.add(new ParamPair(parameter.getKey(), to_data(parameter.getValue())));
        } else if (!data.isMissingNode()) {
            throw illegal_member("data", "an object");
        }
        return parameters;
    }

    private static @NotNull Data to_data(@NotNull JsonNode node) throws RequestException {
        try {
            return Json.to_data(node, Long.MAX_VALUE);
        } catch (IllegalArgumentException e) {
            throw new RequestException("Illegal request: " + e.getMessage());
        }
    }

    private static @NotNull Event create_event(@NotNull JsonNode request) throws RequestException {
        final String name = get_text(request, "event");
        if (name.isEmpty() || name.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)))
            throw new RequestException(String.format("Illegal event name '%s'", name));
        final Event event = Event.new_simple(name);
        // Strings are never evaluated, as the content is no source code.
        if (request.hasNonNull("data"))
            event.content = to_data(request.get("data"));
        return event;
    }

    /**
     * The duration doesn't depend on the number of matching characters.
     */
    private static boolean is_same_token(@NotNull String expected, @NotNull String token) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Returns the next delayed response or the next message with traces.
     *
     * @return null if there is currently nothing to send.
     */
    public @Nullable String next_message() {
        final String result = results.poll();
        if (result != null || position < 0)
            return result;
        final List<TraceHistory.Trace> traces = history.read_after(position, MAX_TRACES_PER_MESSAGE);
        if (traces.isEmpty())
            return null;
        final ObjectNode message = create_message("traces").put("lost", traces.getFirst().sequence() > position + 1);
        final ArrayNode records = message.putArray("records");
        for (TraceHistory.Trace trace : traces)
            records.add(trace.content());
        position = traces.getLast().sequence();
        return to_text(message, null);
    }
}
