package com.bw.fsm.ui.client;

import org.jetbrains.annotations.NotNull;

/**
 * Connection to a program with FSMs.
 */
public interface Connection {

    /**
     * All methods are called by the executor of the connection.
     */
    interface Listener {
        void messageReceived(@NotNull String message);

        /**
         * Called if the connection failed or was closed by the program.
         */
        void connectionClosed(@NotNull String reason);
    }

    void send(@NotNull String message);

    /**
     * Closes the connection. After that, the listener is not called anymore.
     */
    void close();
}
