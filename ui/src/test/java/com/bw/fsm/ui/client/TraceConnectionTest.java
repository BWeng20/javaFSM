package com.bw.fsm.ui.client;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;

import org.testng.annotations.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class TraceConnectionTest {

    @Test
    public void addressIsChecked() {
        assertEquals(TraceConnection.toUri(" localhost:4711 "), URI.create("ws://localhost:4711"));
        assertEquals(TraceConnection.toUri("wss://host:1/path"), URI.create("wss://host:1/path"));
        for (String address : List.of("", "localhost", "http://localhost:4711", "a b:1", "localhost:x")) {
            assertThrows(IllegalArgumentException.class, () -> TraceConnection.toUri(address));
        }
    }

    @Test(timeOut = 20000)
    public void failedConnectionIsReported() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            CompletableFuture<String> reason = new CompletableFuture<>();
            executor.execute(() -> new TraceConnection(URI.create("ws://127.0.0.1:" + port), executor,
                    new TraceConnection.Listener() {
                        @Override
                        public void messageReceived(String message) {
                            reason.completeExceptionally(new AssertionError(message));
                        }

                        @Override
                        public void connectionClosed(String text) {
                            reason.complete(text);
                        }
                    }));
            assertEquals(reason.get(15, TimeUnit.SECONDS), "No server found at this address");
        } finally {
            executor.shutdownNow();
        }
    }
}
