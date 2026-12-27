package com.bw.fsm.websocket;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server that reads events but never confirms them.
 */
final class SilentServer extends WebSocketServer implements AutoCloseable {

    private final CountDownLatch started = new CountDownLatch(1);
    final AtomicInteger events = new AtomicInteger();
    volatile boolean close_after_event;

    SilentServer() throws InterruptedException {
        super(new InetSocketAddress("127.0.0.1", 0), 1);
        setDaemon(true);
        start();
        if (!started.await(20, TimeUnit.SECONDS))
            throw new IllegalStateException("No start");
    }

    @Override
    public void onStart() {
        started.countDown();
    }

    @Override
    public void onOpen(WebSocket socket, ClientHandshake handshake) {
        socket.send("{\"type\":\"hello\",\"protocol\":\"scxml-events\",\"version\":1,\"program\":\"p1\"}");
    }

    @Override
    public void onMessage(WebSocket socket, String message) {
        if (message.contains("\"login\"")) {
            socket.send("{\"type\":\"welcome\"}");
        } else if (message.contains("\"name\":\"e\"")) {
            events.incrementAndGet();
            if (close_after_event)
                socket.close();
        }
    }

    @Override
    public void onClose(WebSocket socket, int code, String reason, boolean remote) {
    }

    @Override
    public void onError(WebSocket socket, Exception error) {
    }

    @Override
    public void close() throws InterruptedException {
        stop(1000);
    }
}
