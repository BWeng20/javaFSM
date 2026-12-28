package com.bw.fsm.tracer;

import com.bw.fsm.*;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Collectors;

/**
 * Interface used to trace methods and
 * states inside the FSM. What is traced can be controlled by
 * {@link #enable_trace} and {@link #disable_trace}, see {@link TraceMode}.
 */
public abstract class Tracer {

    /**
     * Called before the session is started, so always before all other traces of the session.
     *
     * @param control Can be used to control the session until it ends.
     * @param run     Number of the run if the session was started by a {@link com.bw.fsm.FsmServer} or null.
     */
    public void session_started(int sessionId, @NotNull Fsm fsm, @NotNull SessionControl control, @Nullable Integer run) {
        if (StaticOptions.trace_state && this.is_trace(TraceMode.STATES)) {
            this.trace(sessionId, String.format("Session started <%s>", fsm.name));
        }
    }

    /**
     * Called after the end of the session.
     *
     * @param failed True if the session was aborted by an exception.
     */
    public void session_ended(int sessionId, boolean failed) {
        if (StaticOptions.trace_state && this.is_trace(TraceMode.STATES)) {
            this.trace(sessionId, failed ? "Session failed" : "Session ended");
        }
    }

    /**
     * Called by FSM if a transition is taken, before the states are exited and entered.
     */
    public void trace_transition(int sessionId, @NotNull Transition t) {
        if (StaticOptions.trace_state && this.is_trace(TraceMode.STATES)) {
            this.trace(sessionId, String.format("Transition <%s> -> <%s>", t.source,
                    t.target.stream().map(s -> s.name).collect(Collectors.joining(" "))));
        }
    }

    /**
     * Needed by a minimalistic implementation. Default methods below call this
     * Method with a textual representation of the trace-event.
     */
    public abstract void trace(int sessionId, @NotNull String msg);

    /**
     * Enable traces for the specified scope.
     */
    public abstract void enable_trace(@NotNull TraceMode flag);

    /**
     * Disable traces for the specified scope.
     */
    public abstract void disable_trace(@NotNull TraceMode flag);

    /**
     * Return true if the given scape is enabled.
     */
    public abstract boolean is_trace(@NotNull TraceMode flag);

    /**
     * Called by FSM if a method is entered
     */
    public abstract void enter_method(int sessionId, @NotNull String what, @NotNull TraceArgument... arguments);


    /**
     * Called by FSM if a method is exited
     */
    public abstract void exit_method(int sessionId, @NotNull String what, @NotNull TraceArgument... arguments);

    /**
     * Called by FSM if an internal event is sent
     */
    public void event_internal_send(int sessionId, @NotNull Event what) {
        if (StaticOptions.trace_event && this.is_trace(TraceMode.EVENTS)) {
            this.trace(sessionId, String.format("Send Internal Event: %s #%s", what.name, what.invoke_id));
        }
    }

    /**
     * Called by FSM if an internal event is received
     */
    public void event_internal_received(int sessionId, @NotNull Event what) {
        if (StaticOptions.trace_event && this.is_trace(TraceMode.EVENTS)) {
            this.trace(sessionId, String.format(
                            "Received Internal Event: %s, invokeId %s, content %s, param %s",
                            what.name, what.invoke_id, what.content, what.param_values
                    )
            );
        }
    }

    /**
     * Called by FSM if an external event is sent
     */
    public void event_external_sent(int fromSessionId, int toSessionId, @NotNull Event what) {
        if (StaticOptions.trace_event && this.is_trace(TraceMode.EVENTS)) {
            this.trace(fromSessionId, String.format("Send External Event: %s #%s to session #%d", what.name, what.invoke_id, toSessionId));
        }
    }

    /**
     * Called by FSM if an event is sent to a session of another program
     */
    public void event_remote_sent(int fromSessionId, @NotNull String target, @NotNull Event what) {
        if (StaticOptions.trace_event && this.is_trace(TraceMode.EVENTS)) {
            this.trace(fromSessionId, String.format("Send External Event: %s #%s to %s", what.name, what.invoke_id, target));
        }
    }

    /**
     * Called by FSM if an external event is received
     */
    public void event_external_received(int sessionId, @NotNull Event what) {
        if (what.name.startsWith("trace.")) {
            var p = what.name.split("\\.");
            if (p.length == 3) {
                TraceMode t = TraceMode.fromString(p[1]);
                switch (p[2]) {
                    case "on", "ON", "On" -> this.enable_trace(t);
                    case "off", "OFF", "Off" -> this.disable_trace(t);
                    default ->
                            this.trace(sessionId, String.format("Trace event '%s' with illegal flag '%s'. Use 'On' or 'Off'.",
                                    what.name, p[2]));

                }
            }
        }
        if (StaticOptions.trace_event && this.is_trace(TraceMode.EVENTS)) {
            this.trace(sessionId, String.format("Received External Event: %s #%s", what.name, what.invoke_id));
        }
    }

    /**
     * Helper for default implementations.
     */
    protected void trace_state(int sessionId, @NotNull String what, @NotNull State s) {
        if (StaticOptions.trace_state && this.is_trace(TraceMode.STATES)) {
            if (s.name.isEmpty()) {
                this.trace(sessionId, String.format("%s #%d", what, s.id));
            } else {
                this.trace(sessionId, String.format("%s <%s> #%d", what, s.name, s.id));
            }
        }
    }

    /**
     * Called by FSM if a state is entered. Default implementation calls {@link Tracer#trace_state(int, String, State)}.
     */
    public void trace_enter_state(int sessionId, @NotNull State s) {
        if (StaticOptions.trace_state)
            this.trace_state(sessionId, "Enter", s);
    }

    /**
     * Called by FSM if a state is left. Calls [Tracer::trace_state].
     */
    public void trace_exit_state(int sessionId, @NotNull State s) {
        if (StaticOptions.trace_state)
            this.trace_state(sessionId, "Exit", s);
    }

    /**
     * Get trace mode
     */
    public @NotNull TraceMode trace_mode() {
        if (is_trace(TraceMode.ALL)) {
            return TraceMode.ALL;
        } else if (is_trace(TraceMode.EVENTS)) {
            return TraceMode.EVENTS;
        } else if (this.is_trace(TraceMode.STATES)) {
            return TraceMode.STATES;
        } else if (is_trace(TraceMode.METHODS)) {
            return TraceMode.METHODS;
        } else {
            return TraceMode.NONE;
        }
    }

    private static TracerFactory tracer_factory = new DefaultTracerFactory();

    /**
     * Sets the factory for all sessions that are started later.
     *
     * @param tracer_factory The factory or null for the default one.
     */
    public static synchronized void set_tracer_factory(@Nullable TracerFactory tracer_factory) {
        Tracer.tracer_factory = tracer_factory == null ? new DefaultTracerFactory() : tracer_factory;
    }

    /**
     * Creates the tracer for a new session.
     */
    public static synchronized @NotNull Tracer create_tracer() {
        return tracer_factory.create();
    }

    protected @NotNull String value_to_string(@Nullable Object d) {
        if (d instanceof OrderedSet<?> os) {
            return "[" + os.data.stream().map(String::valueOf).collect(Collectors.joining(",")) + "]";
        } else if (d instanceof List<?> os) {
            return "{" + os.data.stream().map(String::valueOf).collect(Collectors.joining(",")) + "}";
        } else if (d instanceof Data data) {
            return data.toString();
        } else if (d instanceof ExecutableContent ec) {
            return executable_content_to_string(ec);
        }
        return String.valueOf(d);
    }

    protected @NotNull String executable_content_to_string(@NotNull ExecutableContent ec) {
        StringBuilder sb = new StringBuilder(100);
        sb.append("{EC type:").append(ec.get_type());
        for (var a : ec.get_trace().entrySet()) {
            sb
                    .append(',')
                    .append(a.getKey())
                    .append(':')
                    .append(value_to_string(a.getValue()));
        }
        sb.append('}');
        return sb.toString();
    }
}
