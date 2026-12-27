package com.bw.fsm.ui.sessions;

/**
 * A session of a monitored FSM.
 *
 * @param address The address of the trace server.
 * @param id      The session id.
 * @param name    The name of the FSM.
 */
public record TraceSession(String address, int id, String name) {
}
