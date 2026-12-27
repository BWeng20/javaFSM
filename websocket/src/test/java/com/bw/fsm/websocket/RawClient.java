package com.bw.fsm.websocket;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Client that doesn't know the protocol.
 */
final class RawClient {

    /**
     * Received after the end of the connection.
     */
    static final String CLOSED = "";

    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final WebSocketClient client;

    RawClient(String address, String origin) {
        client = new WebSocketClient(URI.create(address), origin == null ? Map.of() : Map.of("Origin", origin)) {
            @Override
            public void onOpen(ServerHandshake handshake) {
            }

            @Override
            public void onMessage(String message) {
                messages.add(message);
            }

            @Override
            public void onClose(int code, String reason, boolean remote) {
                messages.add(CLOSED);
            }

            @Override
            public void onError(Exception error) {
            }
        };
        client.setDaemon(true);
    }

    /**
     * Returns false if the server rejects the connection.
     */
    boolean connect() throws InterruptedException {
        return client.connectBlocking(20, TimeUnit.SECONDS);
    }

    void send(String message) {
        client.send(message);
    }

    String receive() throws InterruptedException {
        final String message = messages.poll(20, TimeUnit.SECONDS);
        if (message == null)
            throw new IllegalStateException("No message");
        return message;
    }

    void closeBlocking() throws InterruptedException {
        client.closeBlocking();
    }
}
