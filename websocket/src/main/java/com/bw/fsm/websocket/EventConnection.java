package com.bw.fsm.websocket;

import com.bw.fsm.Event;
import com.bw.fsm.eventIoProcessor.RemoteTarget;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Queue;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The protocol to exchange events with another program, see
 * <a href="https://github.com/BWeng20/ruFSM/blob/main/doc/EventProtocol.md">Event Protocol</a>.<br>
 * Doesn't depend on the kind of transport. The access has to be synchronized by the caller.
 */
final class EventConnection {

    /**
     * Sent with the first message to detect other kinds of servers.
     */
    private static final String PROTOCOL_NAME = "scxml-events";

    /**
     * Changed if the protocol gets incompatible.
     */
    private static final int PROTOCOL_VERSION = 1;

    static final int MAX_MESSAGE_SIZE = 1024 * 1024;

    // Limits for events that are not confirmed by the receiver.
    private static final int MAX_UNCONFIRMED = 1000;
    private static final int MAX_UNCONFIRMED_SIZE = 16 * 1024 * 1024;

    private static final Pattern PROGRAM_PATTERN = Pattern.compile("[A-Za-z0-9]+");

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final SecureRandom RANDOM = new SecureRandom();

    private enum Phase {
        /**
         * This program accepted the connection.
         */
        wait_for_login,
        /**
         * This program opened the connection.
         */
        wait_for_hello,
        wait_for_welcome,
        open,
        closed
    }

    /**
     * Result of a received message.
     */
    sealed interface Received {
    }

    /**
     * The event has to be sent to a local session, the result has to be passed to {@link #answer(long, String)}.
     */
    record ReceivedEvent(long id, @NotNull RemoteTarget target, @NotNull Event event) implements Received {
    }

    /**
     * The other program rejected an event. The handler must not be called as long as the connection is locked.
     */
    record Failed(@NotNull Consumer<String> on_failure, @NotNull String message) implements Received {
    }

    private record Unconfirmed(int size, @NotNull Consumer<String> on_failure) {
    }

    /**
     * Identification of this program.
     */
    private final String program;
    /**
     * The program that accepts the connection expects a proof for its token.
     */
    private final @Nullable String token;
    private @Nullable String challenge;
    private Phase phase;
    private @Nullable String peer;
    /**
     * Messages with higher priority than events.
     */
    private final Queue<String> answers = new ArrayDeque<>();
    /**
     * Events that are not sent yet.
     */
    private final Queue<String> events = new ArrayDeque<>();
    private final TreeMap<Long, Unconfirmed> unconfirmed = new TreeMap<>();
    private int unconfirmed_size = 0;
    private long last_id = 0;

    private EventConnection(@NotNull String program, @Nullable String token, @NotNull Phase phase) {
        this.program = program;
        this.token = token;
        this.phase = phase;
    }

    /**
     * A connection that was opened by this program.
     */
    static @NotNull EventConnection opened(@NotNull String program, @Nullable String token) {
        return new EventConnection(program, token, Phase.wait_for_hello);
    }

    /**
     * A connection that was opened by the other program.
     *
     * @param token If set, the other program needs to know it.
     */
    static @NotNull EventConnection accepted(@NotNull String program, @Nullable String token) {
        final var connection = new EventConnection(program, token, Phase.wait_for_login);
        final ObjectNode hello = create_message("hello").put("protocol", PROTOCOL_NAME)
                .put("version", PROTOCOL_VERSION).put("program", program);
        if (token != null) {
            connection.challenge = random_text(32);
            hello.put("challenge", connection.challenge);
        }
        connection.add_answer(hello);
        return connection;
    }

    /**
     * Gets random bytes as hexadecimal text.
     */
    static @NotNull String random_text(int size) {
        final byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /**
     * The proof to know the token. The token itself is never sent.
     */
    static @NotNull String create_proof(@NotNull String token, @Nullable String challenge, @NotNull String program) {
        try {
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            final String text = PROTOCOL_NAME + "\n" + challenge + "\n" + program;
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            // Each Java has to support this algorithm.
            throw new IllegalStateException(e);
        }
    }

    private static @NotNull ObjectNode create_message(@NotNull String type) {
        return JsonNodeFactory.instance.objectNode().put("type", type);
    }

    private static @NotNull String to_text(@NotNull ObjectNode message) {
        try {
            return MAPPER.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void add_answer(@NotNull ObjectNode message) {
        answers.add(to_text(message));
    }

    /**
     * Identification of the other program. Null if it is not known yet or not known anymore.
     */
    @Nullable String peer() {
        return is_open() ? peer : null;
    }

    boolean is_open() {
        return phase == Phase.open;
    }

    /**
     * The event that waits longest for its confirmation or null.
     */
    @Nullable Long oldest_unconfirmed() {
        return unconfirmed.isEmpty() ? null : unconfirmed.firstKey();
    }

    /**
     * Gets the next message to send or null.
     */
    @Nullable String next_message() {
        final String answer = answers.poll();
        return answer == null && is_open() ? events.poll() : answer;
    }

    /**
     * Adds an event. If the connection is not open yet, it waits.
     *
     * @param message    See {@link RemoteEvents#create_message(RemoteTarget, Event)}
     * @param on_failure Is called with the reason if the event was possibly not delivered.
     * @return false if the connection is closed, another one can be used.
     * @throws IOException If the event can't be sent by any connection.
     */
    boolean send(@NotNull ObjectNode message, @NotNull Consumer<String> on_failure) throws IOException {
        if (phase == Phase.closed)
            return false;
        final long id = last_id + 1;
        final String text = to_text(message.put("id", id));
        final int size = text.getBytes(StandardCharsets.UTF_8).length;
        if (size > MAX_MESSAGE_SIZE)
            throw new IOException(String.format("The event is too large (%d bytes, maximum is %d)", size, MAX_MESSAGE_SIZE));
        if (unconfirmed.size() >= MAX_UNCONFIRMED || unconfirmed_size + size > MAX_UNCONFIRMED_SIZE)
            throw new IOException("Too many events are not confirmed yet");
        last_id = id;
        unconfirmed_size += size;
        unconfirmed.put(id, new Unconfirmed(size, on_failure));
        events.add(text);
        return true;
    }

    /**
     * Handles a message of the other program.
     *
     * @return null if there is nothing to do.
     * @throws ProtocolException The connection can't be used anymore.
     */
    @Nullable Received receive(@NotNull String text) throws ProtocolException {
        final JsonNode message;
        final String type;
        try {
            message = MAPPER.readTree(text);
            type = RemoteEvents.get_text(message, "type");
            if (type.equals("error") && !message.hasNonNull("id"))
                throw new ProtocolException(RemoteEvents.get_text(message, "message"));
            switch (phase) {
                case wait_for_hello -> {
                    if (type.equals("hello")) {
                        handle_hello(message);
                        return null;
                    }
                }
                case wait_for_login -> {
                    if (type.equals("login")) {
                        handle_login(message);
                        return null;
                    }
                }
                case wait_for_welcome -> {
                    if (type.equals("welcome")) {
                        phase = Phase.open;
                        return null;
                    }
                }
                case open -> {
                    switch (type) {
                        case "event" -> {
                            return handle_event(message);
                        }
                        case "ok" -> {
                            remove_unconfirmed(get_id(message));
                            return null;
                        }
                        case "error" -> {
                            final Unconfirmed event = remove_unconfirmed(get_id(message));
                            return event == null ? null
                                    : new Failed(event.on_failure, RemoteEvents.get_text(message, "message"));
                        }
                    }
                }
                case closed -> {
                    return null;
                }
            }
        } catch (JsonProcessingException e) {
            throw new ProtocolException("Illegal message: " + e.getOriginalMessage());
        } catch (IllegalArgumentException e) {
            throw new ProtocolException(e.getMessage());
        }
        throw new ProtocolException(String.format("Unexpected message '%s' in phase '%s'", type, phase));
    }

    private void handle_hello(@NotNull JsonNode message) throws ProtocolException {
        final String protocol = RemoteEvents.get_text(message, "protocol");
        if (!protocol.equals(PROTOCOL_NAME))
            throw new ProtocolException(String.format("Unknown protocol '%s'", protocol));
        check_version(message);
        peer = RemoteEvents.get_text(message, "program");
        final ObjectNode login = create_message("login").put("version", PROTOCOL_VERSION).put("program", program);
        if (message.hasNonNull("challenge")) {
            if (token == null)
                throw new ProtocolException("The program needs a token");
            login.put("proof", create_proof(token, RemoteEvents.get_text(message, "challenge"), program));
        }
        phase = Phase.wait_for_welcome;
        add_answer(login);
    }

    private void handle_login(@NotNull JsonNode message) throws ProtocolException {
        check_version(message);
        final String other_program = RemoteEvents.get_text(message, "program");
        if (!PROGRAM_PATTERN.matcher(other_program).matches())
            throw new ProtocolException("Illegal identification of the program");
        if (token != null) {
            final String proof = message.hasNonNull("proof") ? RemoteEvents.get_text(message, "proof") : "";
            // The duration doesn't depend on the number of matching characters.
            if (!MessageDigest.isEqual(create_proof(token, challenge, other_program).getBytes(StandardCharsets.UTF_8),
                    proof.getBytes(StandardCharsets.UTF_8)))
                throw new ProtocolException("Wrong token");
        }
        peer = other_program;
        phase = Phase.open;
        add_answer(create_message("welcome"));
    }

    private static void check_version(@NotNull JsonNode message) throws ProtocolException {
        final JsonNode version = message.get("version");
        if (version == null || !version.isInt() || version.intValue() != PROTOCOL_VERSION)
            throw new ProtocolException(String.format(
                    "Version %s of the protocol is not supported, %d is expected", version, PROTOCOL_VERSION));
    }

    private @Nullable Received handle_event(@NotNull JsonNode message) throws IllegalArgumentException {
        final long id = get_id(message);
        try {
            final RemoteTarget target = RemoteTarget.parse(RemoteEvents.get_text(message, "target"));
            return new ReceivedEvent(id, target, RemoteEvents.read_event(message, peer));
        } catch (IllegalArgumentException e) {
            answer(id, e.getMessage());
            return null;
        }
    }

    private static long get_id(@NotNull JsonNode message) throws IllegalArgumentException {
        final JsonNode id = message.get("id");
        if (id == null || !id.isIntegralNumber() || !id.canConvertToLong())
            throw new IllegalArgumentException("Illegal message: 'id' is missing or no number");
        return id.longValue();
    }

    private @Nullable Unconfirmed remove_unconfirmed(long id) {
        final Unconfirmed event = unconfirmed.remove(id);
        if (event != null)
            unconfirmed_size -= event.size;
        return event;
    }

    /**
     * Tells the other program whether a session got the event.
     *
     * @param error null if the event is in the queue of the session.
     */
    void answer(long id, @Nullable String error) {
        if (phase != Phase.closed)
            add_answer(error == null ? create_message("ok").put("id", id)
                    : create_message("error").put("id", id).put("message", error));
    }

    /**
     * Creates the message to inform the other program that the connection can't be used anymore.
     */
    static @NotNull String create_failure(@Nullable String message) {
        return to_text(create_message("error").put("message", message));
    }

    /**
     * Has to be called at the end of the connection.
     *
     * @return The handlers of all events that are not confirmed.
     */
    @NotNull List<Consumer<String>> close() {
        phase = Phase.closed;
        answers.clear();
        events.clear();
        final List<Consumer<String>> handlers = new ArrayList<>();
        unconfirmed.values().forEach(event -> handlers.add(event.on_failure));
        unconfirmed.clear();
        unconfirmed_size = 0;
        return handlers;
    }
}
