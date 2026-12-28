package com.bw.fsm.tracer;

import org.jetbrains.annotations.NotNull;

public interface TracerFactory {

    /**
     * Called for each new session, so a session can change its trace modes without affecting others.
     */
    @NotNull Tracer create();
}
