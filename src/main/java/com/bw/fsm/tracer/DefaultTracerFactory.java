package com.bw.fsm.tracer;

/**
 * TracerFactory that creates a {@link DefaultTracer}.
 */
public class DefaultTracerFactory implements TracerFactory {

    @Override
    public Tracer create() {
        return new DefaultTracer();
    }
}
