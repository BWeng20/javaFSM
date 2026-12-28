package com.bw.fsm.server;

import com.bw.fsm.Event;
import com.bw.fsm.Fsm;
import com.bw.fsm.SessionControl;
import com.bw.fsm.State;
import com.bw.fsm.Transition;
import com.bw.fsm.tracer.DefaultTracer;
import com.bw.fsm.tracer.TracerFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Adds sessions, states, transitions and events to a {@link TraceHistory}, independent of the trace mode.<br>
 * All traces are also printed by the default tracer, which considers the trace mode as usual.
 */
public final class RecordTracer extends DefaultTracer {

    private final TraceHistory history;

    public RecordTracer(@NotNull TraceHistory history) {
        this.history = history;
    }

    /**
     * Creates tracers for a common history. To be used with
     * {@link com.bw.fsm.tracer.Tracer#set_tracer_factory(TracerFactory)}.
     */
    public static @NotNull TracerFactory create_factory(@NotNull TraceHistory history) {
        return () -> new RecordTracer(history);
    }

    @Override
    public void session_started(int sessionId, @NotNull Fsm fsm, @NotNull SessionControl control, @Nullable Integer run) {
        history.add_session(sessionId, fsm, control, run);
        super.session_started(sessionId, fsm, control, run);
    }

    @Override
    public void session_ended(int sessionId, boolean failed) {
        history.end_session(sessionId, failed);
        super.session_ended(sessionId, failed);
    }

    @Override
    public void trace_transition(int sessionId, @NotNull Transition t) {
        final ObjectNode content = TraceHistory.create_trace("transitionTaken");
        content.put("source", t.source.name);
        // Source and index identify the transition, also if the same FSM is loaded again.
        content.put("index", t.source.transitions.data.indexOf(t));
        content.set("targets", FsmModel.get_names(t.target));
        content.set("events", FsmModel.get_events(t));
        history.add(sessionId, content);
        super.trace_transition(sessionId, t);
    }

    @Override
    public void trace_enter_state(int sessionId, @NotNull State s) {
        history.enter_state(sessionId, s.name);
        super.trace_enter_state(sessionId, s);
    }

    @Override
    public void trace_exit_state(int sessionId, @NotNull State s) {
        history.exit_state(sessionId, s.name);
        super.trace_exit_state(sessionId, s);
    }

    @Override
    public void event_internal_send(int sessionId, @NotNull Event what) {
        history.add_event(sessionId, "internalEventSent", what, null);
        super.event_internal_send(sessionId, what);
    }

    @Override
    public void event_internal_received(int sessionId, @NotNull Event what) {
        history.add_event(sessionId, "internalEventReceived", what, null);
        super.event_internal_received(sessionId, what);
    }

    @Override
    public void event_external_sent(int fromSessionId, int toSessionId, @NotNull Event what) {
        history.add_event(fromSessionId, "externalEventSent", what, toSessionId);
        super.event_external_sent(fromSessionId, toSessionId, what);
    }

    @Override
    public void event_remote_sent(int fromSessionId, @NotNull String target, @NotNull Event what) {
        history.add_remote_event(fromSessionId, what, target);
        super.event_remote_sent(fromSessionId, target, what);
    }

    @Override
    public void event_external_received(int sessionId, @NotNull Event what) {
        history.add_event(sessionId, "externalEventReceived", what, null);
        super.event_external_received(sessionId, what);
    }
}
