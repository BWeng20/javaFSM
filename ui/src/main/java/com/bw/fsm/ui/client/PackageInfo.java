package com.bw.fsm.ui.client;

/**
 * An FSM that can be started by the server.
 *
 * @param version The newest version.
 */
public record PackageInfo(String name, int version) {
    @Override
    public String toString() {
        return name + " v" + version;
    }
}
