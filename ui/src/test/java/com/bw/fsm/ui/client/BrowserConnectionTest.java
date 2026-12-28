package com.bw.fsm.ui.client;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class BrowserConnectionTest {

    private ExecutorService executor;
    /**
     * All calls of the listener.
     */
    private BlockingQueue<String> calls;
    private BrowserConnection connection;

    private final class Listener implements BrowserConnection.Listener {
        @Override
        public void waitingForPage(String address) {
            calls.add(address);
        }

        @Override
        public void waitingFailed(String reason) {
            calls.add("failed " + reason);
        }

        @Override
        public void messageReceived(String message) {
            calls.add("message " + message);
            connection.send("answer " + message);
        }

        @Override
        public void connectionClosed(String reason) {
            calls.add("closed");
        }
    }

    private static final class Page extends WebSocketClient {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();

        Page(String address, String origin) {
            super(URI.create(address), origin == null ? Map.of() : Map.of("Origin", origin));
        }

        @Override
        public void onOpen(ServerHandshake handshake) {
            // Nothing to do.
        }

        @Override
        public void onMessage(String message) {
            messages.add(message);
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
            messages.add("closed " + reason);
        }

        @Override
        public void onError(Exception error) {
            // Followed by onClose.
        }
    }

    @BeforeMethod
    public void prepare() {
        executor = Executors.newSingleThreadExecutor();
        calls = new LinkedBlockingQueue<>();
    }

    @AfterMethod(alwaysRun = true)
    public void cleanUp() {
        if (connection != null) {
            connection.close();
        }
        executor.shutdown();
    }

    private void start(int port) throws Exception {
        executor.submit(() -> {
            connection = new BrowserConnection(port, executor, new Listener());
        }).get();
    }

    private static String next(BlockingQueue<String> queue) throws InterruptedException {
        return String.valueOf(queue.poll(10, TimeUnit.SECONDS));
    }

    @Test(timeOut = 30000)
    public void pagesCanConnectOneAfterTheOther() throws Exception {
        start(0);
        String address = next(calls);
        for (int i = 0; i < 3; i++) {
            Page page = new Page(address, "http://localhost:8000");
            assertTrue(page.connectBlocking());
            for (int n = 0; n < 100; n++) {
                page.send("m" + n);
                assertEquals(next(calls), "message m" + n);
                assertEquals(next(page.messages), "answer m" + n);
            }
            Page other = new Page(address, null);
            // Is possibly closed again before this returns.
            other.connectBlocking();
            assertEquals(next(other.messages), "closed Another page is already connected");
            page.closeBlocking();
            assertEquals(next(calls), "closed");
        }
    }

    @Test(timeOut = 30000)
    public void foreignPagesAreRejected() throws Exception {
        start(0);
        String address = next(calls);
        for (String origin : List.of("https://example.com", "null", "http://localhost.example.com", "file://")) {
            assertFalse(new Page(address, origin).connectBlocking(), origin);
        }
        assertTrue(calls.isEmpty());
    }

    @Test(timeOut = 30000)
    public void usedPortIsReported() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            start(socket.getLocalPort());
            assertEquals(next(calls), "failed Port " + socket.getLocalPort() + " is already used by another program");
        }
    }

    @Test(timeOut = 30000)
    public void listenerIsNotCalledAfterClose() throws Exception {
        start(0);
        Page page = new Page(next(calls), null);
        assertTrue(page.connectBlocking());
        executor.submit(connection::close).get();
        assertTrue(next(page.messages).startsWith("closed"));
        executor.submit(() -> connection.send("ignored")).get();
        assertTrue(calls.isEmpty());
    }
}
