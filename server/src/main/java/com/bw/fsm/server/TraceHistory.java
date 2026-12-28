package com.bw.fsm.server;

import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.Fsm;
import com.bw.fsm.RequestException;
import com.bw.fsm.SessionControl;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Keeps the last traces of all sessions and the current status of the sessions, both as JSON. See "Trace Protocol" for
 * the content.<br>
 * Sessions are never blocked by slow readers. If a reader is too slow, it misses the oldest traces.
 */
public final class TraceHistory {

    /**
     * Number of ended sessions that are kept.
     */
    private static final int MAX_ENDED_SESSIONS = 100;

    /**
     * @param sequence Consecutive number, starting with 1.
     * @param content  Must not be modified.
     */
    record Trace(long sequence, @NotNull ObjectNode content) {
    }

    record Snapshot(long sequence, @NotNull ArrayNode sessions) {
    }

    private static final class Session {
        /**
         * The members that never change.
         */
        final ObjectNode description;
        final ObjectNode model;
        final SessionControl control;
        String phase = "running";
        /**
         * In the order they were entered.
         */
        final List<String> active_states = new ArrayList<>();

        Session(@NotNull ObjectNode description, @NotNull ObjectNode model, @NotNull SessionControl control) {
            this.description = description;
            this.model = model;
            this.control = control;
        }

        boolean has_ended() {
            return phase.equals("ended") || phase.equals("failed");
        }
    }

    private final Trace[] traces;
    private long last_sequence = 0;
    private final Map<Integer, Session> sessions = new TreeMap<>();
    private final Deque<Integer> ended_sessions = new ArrayDeque<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    /**
     * @param capacity Maximal number of traces to keep.
     */
    public TraceHistory(int capacity) {
        traces = new Trace[Math.max(1, capacity)];
    }

    /**
     * The listener is called after each change, possibly by the thread of a session. So it must not block.
     */
    void add_listener(@NotNull Runnable listener) {
        listeners.add(listener);
    }

    void remove_listener(@NotNull Runnable listener) {
        listeners.remove(listener);
    }

    private void notify_listeners() {
        for (Runnable listener : listeners)
            listener.run();
    }

    /**
     * Adds the start of a session.
     *
     * @param control Used to control the session until it ends.
     * @param run     Set if the session belongs to a run of a server.
     */
    void add_session(int session, @NotNull Fsm fsm, @NotNull SessionControl control, @Nullable Integer run) {
        final ObjectNode description = JsonNodeFactory.instance.objectNode();
        description.put("name", FsmModel.get_name(fsm));
        if (fsm.file != null)
            description.put("file", fsm.file);
        if (fsm.parent_session_id != null)
            description.put("parent", fsm.parent_session_id);
        if (fsm.caller_invoke_id != null)
            description.put("invokeId", fsm.caller_invoke_id);
        if (run != null)
            description.put("run", run);
        final ObjectNode started = create_trace("sessionStarted");
        started.setAll(description);
        started.put("datamodel", fsm.datamodel);
        final ObjectNode model = FsmModel.create(fsm);
        synchronized (this) {
            sessions.put(session, new Session(description, model, control));
            add_trace(session, started);
        }
        notify_listeners();
    }

    static @NotNull ObjectNode create_trace(@NotNull String type) {
        return JsonNodeFactory.instance.objectNode().put("type", type);
    }

    /**
     * Has to be called by a synchronized method.
     */
    private void add_trace(int session, @NotNull ObjectNode content) {
        ++last_sequence;
        content.put("sequence", last_sequence);
        content.put("timeMs", System.currentTimeMillis());
        content.put("session", session);
        traces[(int) (last_sequence % traces.length)] = new Trace(last_sequence, content);
    }

    /**
     * Adds a trace and updates the status of the session.
     */
    private void add(int session, @NotNull ObjectNode content, @NotNull Consumer<Session> update) {
        synchronized (this) {
            final Session status = sessions.get(session);
            if (status != null)
                update.accept(status);
            add_trace(session, content);
        }
        notify_listeners();
    }

    void add(int session, @NotNull ObjectNode content) {
        add(session, content, status -> {
        });
    }

    void add_event(int session, @NotNull String type, @NotNull Event event, @Nullable Integer to) {
        final ObjectNode content = create_trace(type);
        content.set("event", create_event(event));
        if (to != null)
            content.put("to", to);
        add(session, content);
    }

    /**
     * Adds an event for a session of another program.
     */
    void add_remote_event(int session, @NotNull Event event, @NotNull String target) {
        final ObjectNode content = create_trace("remoteEventSent");
        content.set("event", create_event(event));
        content.put("target", target);
        add(session, content);
    }

    private static @NotNull ObjectNode create_event(@NotNull Event event) {
        final ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("name", event.name);
        node.put("eventType", event.etype.name());
        if (event.sendid != null)
            node.put("sendId", event.sendid);
        if (event.invoke_id != null)
            node.put("invokeId", event.invoke_id);
        if (event.origin != null)
            node.put("origin", event.origin);
        if (event.content != null && event.content != Data.None.NONE) {
            node.set("data", JsonTool.from_data(event.content));
        } else if (event.param_values != null && !event.param_values.isEmpty()) {
            final ObjectNode data = node.putObject("data");
            for (var param : event.param_values)
                data.set(param.name, JsonTool.from_data(param.value));
        }
        return node;
    }

    void enter_state(int session, @NotNull String state) {
        add(session, create_trace("stateEntered").put("state", state), status -> status.active_states.add(state));
    }

    void exit_state(int session, @NotNull String state) {
        add(session, create_trace("stateExited").put("state", state), status -> status.active_states.remove(state));
    }

    /**
     * @param failed True if the session was aborted by an exception.
     */
    void end_session(int session, boolean failed) {
        add(session, create_trace("sessionEnded").put("failed", failed), status -> {
            status.phase = failed ? "failed" : "ended";
            ended_sessions.add(session);
            if (ended_sessions.size() > MAX_ENDED_SESSIONS)
                sessions.remove(ended_sessions.remove());
        });
    }

    /**
     * Gets the first traces after the specified sequence number, 0 for all kept traces.<br>
     * If the first one is not the direct successor, traces were lost.
     */
    synchronized @NotNull List<Trace> read_after(long sequence, int max) {
        final long first = Math.max(sequence + 1, last_sequence - traces.length + 1);
        final long end = Math.min(last_sequence, first + max - 1);
        final List<Trace> result = new ArrayList<>();
        for (long s = Math.max(1, first); s <= end; ++s)
            result.add(traces[(int) (s % traces.length)]);
        return result;
    }

    /**
     * Sequence number of the last trace, 0 if there was none.
     */
    synchronized long get_last_sequence() {
        return last_sequence;
    }

    /**
     * Gets the status of all running and of the last ended sessions, together with the sequence number of the last
     * considered trace.
     */
    synchronized @NotNull Snapshot get_snapshot() {
        final ArrayNode result = JsonNodeFactory.instance.arrayNode();
        sessions.forEach((id, session) -> {
            final ObjectNode status = result.addObject().put("session", id);
            status.setAll(session.description);
            status.put("phase", session.phase);
            final ArrayNode states = status.putArray("activeStates");
            session.active_states.forEach(states::add);
        });
        return new Snapshot(last_sequence, result);
    }

    private @NotNull Session get_session(int id) throws RequestException {
        final Session session = sessions.get(id);
        if (session == null)
            throw new RequestException(String.format("Unknown session %d", id));
        return session;
    }

    private @NotNull SessionControl get_control(int id) throws RequestException {
        final Session session = get_session(id);
        if (session.has_ended())
            throw already_ended(id);
        return session.control;
    }

    private static @NotNull RequestException already_ended(int session) {
        return new RequestException(String.format("Session %d has already ended", session));
    }

    /**
     * Gets the model of a session of the snapshot. It must not be modified.
     */
    synchronized @NotNull ObjectNode get_model(int session) throws RequestException {
        return get_session(session).model;
    }

    /**
     * Adds an event to the external event queue of a session.
     */
    synchronized void send_event(int session, @NotNull Event event) throws RequestException {
        if (!get_control(session).send_event(event))
            throw already_ended(session);
    }

    /**
     * Cancels a session and all sessions that were invoked by it. The current transition is finished before, events in
     * the queue are not handled.<br>
     * If the session was invoked itself, the parent is not informed, as there is no such event in SCXML.
     */
    synchronized void cancel_session(int session) throws RequestException {
        if (!get_control(session).cancel())
            throw already_ended(session);
    }

    /**
     * Pauses a session, see {@link SessionControl#pause(Object)}.
     *
     * @param owner See {@link #release_sessions(Object)}
     */
    void pause_session(int session, @NotNull Object owner) throws RequestException {
        synchronized (this) {
            if (!get_control(session).pause(owner))
                return;
            sessions.get(session).phase = "paused";
            add_trace(session, create_trace("sessionPaused"));
        }
        notify_listeners();
    }

    /**
     * Continues a paused session, independent of who has paused it.
     */
    void resume_session(int session) throws RequestException {
        synchronized (this) {
            // The session can't trace anything before this block is finished.
            if (!get_control(session).resume())
                return;
            add_resumed(session);
        }
        notify_listeners();
    }

    private void add_resumed(int session) {
        sessions.get(session).phase = "running";
        add_trace(session, create_trace("sessionResumed"));
    }

    /**
     * Lets a paused session handle one event with all transitions that follow from it. If there is none, the session
     * is paused again after the next one.
     */
    synchronized void step_session(int session) throws RequestException {
        if (!get_control(session).step())
            throw new RequestException(String.format("Session %d is not paused", session));
    }

    /**
     * Continues all sessions that are paused by this owner only.
     */
    void release_sessions(@NotNull Object owner) {
        synchronized (this) {
            sessions.forEach((id, session) -> {
                if (!session.has_ended() && session.control.release(owner))
                    add_resumed(id);
            });
        }
        notify_listeners();
    }

    /**
     * Evaluates an expression in the datamodel of the session, see {@link SessionControl#evaluate}.
     */
    void evaluate(int session, @NotNull String expression, @NotNull Consumer<Data> callback) throws RequestException {
        final SessionControl control;
        synchronized (this) {
            control = get_control(session);
        }
        control.evaluate(expression, callback);
    }
}
