package com.bw.fsm.ui.sessions;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A run of an uploaded FSM: the started session with all sessions that are invoked by it.
 *
 * @param name        The name that was specified for the run or null.
 * @param packageName Null as long as it is unknown.
 */
public record FsmRun(int id, @Nullable String name, @Nullable String packageName, int version) {

    static @NotNull FsmRun unknown(int id) {
        return new FsmRun(id, null, null, 0);
    }

    public boolean isKnown() {
        return packageName != null;
    }

    @Override
    public String toString() {
        if (!isKnown()) {
            return "#" + id;
        }
        String source = packageName + " v" + version;
        return "#" + id + " " + (name == null ? source : name + " (" + source + ")");
    }
}
