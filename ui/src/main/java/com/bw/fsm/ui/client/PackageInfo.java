package com.bw.fsm.ui.client;

import org.jetbrains.annotations.NotNull;

/**
 * An FSM that can be started by the server.
 *
 * @param version The newest version.
 */
public record PackageInfo(@NotNull String name, int version) {
    @Override
    public String toString() {
        return name + " v" + version;
    }
}
