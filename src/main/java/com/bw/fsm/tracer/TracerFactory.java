package com.bw.fsm.tracer;

public interface TracerFactory {

    /**
     * Called for each new session, so a session can change its trace modes without affecting others.
     */
    Tracer create();
}
