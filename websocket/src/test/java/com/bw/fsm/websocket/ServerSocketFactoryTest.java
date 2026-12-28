package com.bw.fsm.websocket;

import org.java_websocket.WebSocket;
import org.java_websocket.WebSocketAdapter;
import org.java_websocket.WebSocketImpl;
import org.java_websocket.drafts.Draft;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.testng.annotations.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class ServerSocketFactoryTest {

    /**
     * Extends the short time in which the server can miss a message.
     */
    private static final class SlowFactory extends ServerSocketFactory {
        @Override
        public WebSocketImpl createWebSocket(WebSocketAdapter listener, List<Draft> drafts) {
            return new CheckedSocket(listener, drafts) {
                @Override
                public boolean isFlushAndClose() {
                    // Is called by the server between the check of the queue and the end of the write access.
                    if (Thread.currentThread().getName().startsWith("WebSocketSelector"))
                        LockSupport.parkNanos(1_000_000);
                    return super.isFlushAndClose();
                }
            };
        }
    }

    @Test
    public void answers_are_always_sent() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final var address = new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 0);
        final WebSocketServer server = new WebSocketServer(address) {
            @Override
            public void onOpen(WebSocket socket, ClientHandshake handshake) {
                socket.send("hello");
            }

            @Override
            public void onClose(WebSocket socket, int code, String reason, boolean remote) {
            }

            @Override
            public void onMessage(WebSocket socket, String message) {
                socket.send("answer " + message);
            }

            @Override
            public void onError(WebSocket socket, Exception error) {
            }

            @Override
            public void onStart() {
                started.countDown();
            }
        };
        server.setWebSocketFactory(new SlowFactory());
        server.setDaemon(true);
        server.start();
        assertTrue(started.await(20, TimeUnit.SECONDS));
        try {
            final RawClient client = new RawClient("ws://127.0.0.1:" + server.getPort() + "/", null);
            assertTrue(client.connect());
            assertEquals(client.receive(), "hello");
            for (int i = 0; i < 100; ++i) {
                client.send(String.valueOf(i));
                assertEquals(client.receive(), "answer " + i);
            }
            client.closeBlocking();
        } finally {
            server.stop(1000);
        }
    }
}
