package com.bw.fsm.websocket;

import org.jetbrains.annotations.NotNull;

/**
 * Sends messages to another program. No method waits for the other program.
 */
interface Transport {

    /**
     * Adds a message to the queue. Has no effect if there is no connection.
     */
    void send(@NotNull String message);

    boolean is_open();

    /**
     * Number of messages that are not sent yet.
     */
    int get_pending();

    /**
     * Sends the remaining messages and closes the connection.
     *
     * @param code   Code of a WebSocket close frame.
     * @param reason Short reason for the other program.
     */
    void close(int code, @NotNull String reason);
}
