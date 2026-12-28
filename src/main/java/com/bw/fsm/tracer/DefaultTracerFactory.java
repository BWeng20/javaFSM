package com.bw.fsm.tracer;

import org.jetbrains.annotations.NotNull;

/**
 * TracerFactory that creates a {@link DefaultTracer}.
 */
public class DefaultTracerFactory implements TracerFactory {

    @Override
    public @NotNull Tracer create() {
        return new DefaultTracer();
    }
}
