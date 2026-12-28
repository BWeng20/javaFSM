package com.bw.fsm.websocket;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * The connection can't be used anymore.
 */
final class ProtocolException extends IOException {

    ProtocolException(@Nullable String message) {
        super(message);
    }
}
