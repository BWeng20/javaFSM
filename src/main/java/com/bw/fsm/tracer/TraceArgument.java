package com.bw.fsm.tracer;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight container for argument descriptions
 */
public class TraceArgument {

    public final String name;
    public final Object value;

    public TraceArgument(@NotNull String name, @Nullable Object o) {
        this.name = name;
        this.value = o;
    }
}
