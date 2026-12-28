package com.bw.fsm.tracer;

import com.bw.fsm.Log;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Trace mode for FSM Tracer.
 */
public enum TraceMode {
    /**
     * Method calls of the FSM runtime, only to debug the runtime itself.
     * Needs {@link com.bw.fsm.StaticOptions#trace_method}.
     */
    METHODS,
    STATES,
    EVENTS,
    ARGUMENTS,
    RESULTS,
    ALL,
    NONE;

    public static @NotNull TraceMode fromString(@Nullable String trace_name) {
        if (trace_name == null)
            return TraceMode.STATES;
        return switch (trace_name.toLowerCase(Locale.CANADA)) {
            case "methods" -> TraceMode.METHODS;
            case "states" -> TraceMode.STATES;
            case "events" -> TraceMode.EVENTS;
            case "arguments" -> TraceMode.ARGUMENTS;
            case "results" -> TraceMode.RESULTS;
            case "all" -> TraceMode.ALL;
            default -> {
                Log.warn("Unknown trace mode %s", trace_name);
                yield TraceMode.STATES;
            }
        };
    }
}
