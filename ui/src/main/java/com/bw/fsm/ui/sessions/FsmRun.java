package com.bw.fsm.ui.sessions;

/**
 * A run of an uploaded FSM: the started session with all sessions that are invoked by it.
 *
 * @param packageName Null as long as it is unknown.
 */
public record FsmRun(int id, String packageName, int version) {

    static FsmRun unknown(int id) {
        return new FsmRun(id, null, 0);
    }

    public boolean isKnown() {
        return packageName != null;
    }

    @Override
    public String toString() {
        return "#" + id + (isKnown() ? " " + packageName + " v" + version : "");
    }
}
