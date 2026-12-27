package com.bw.fsm.ui.sessions;

/**
 * A trace of a session.
 *
 * @param timeMs Milliseconds since 1970-01-01 UTC.
 * @param text   Description for the user.
 */
public record TraceEntry(long timeMs, String text) {
}
