package com.bw.fsm.websocket;

import java.io.IOException;

/**
 * The connection can't be used anymore.
 */
final class ProtocolException extends IOException {

    ProtocolException(String message) {
        super(message);
    }
}
