package com.bw.fsm;

/**
 * A started session together with all sessions that are invoked by it, directly or indirectly.
 */
final class Run {

    final int id;

    /**
     * True if all sessions are cancelled, also the ones that are started later.
     */
    volatile boolean stopped = false;

    Run(int id) {
        this.id = id;
    }
}
