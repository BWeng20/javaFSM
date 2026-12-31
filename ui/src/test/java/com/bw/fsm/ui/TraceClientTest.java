package com.bw.fsm.ui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.testng.annotations.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;

public class TraceClientTest {

    /**
     * Knows only the requests that are needed to start a file.
     */
    private static final class Server extends WebSocketServer {

        private final ObjectMapper mapper = new ObjectMapper();
        final BlockingQueue<JsonNode> commands = new LinkedBlockingQueue<>();
        /**
         * The file the server was started with or null.
         */
        volatile String startedFile;

        Server(int port) {
            super(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 1);
            setDaemon(true);
        }

        private void send(WebSocket socket, String message) {
            socket.send(message);
            checkSent(socket);
        }

        /**
         * The library can miss a message, see {@link com.bw.fsm.ui.client.BrowserConnection}.
         */
        private void checkSent(WebSocket socket) {
            CompletableFuture.delayedExecutor(2, TimeUnit.MILLISECONDS).execute(() -> {
                if (socket.hasBufferedData() && socket.isOpen()) {
                    onWriteDemand(socket);
                    checkSent(socket);
                }
            });
        }

        @Override
        public void onOpen(WebSocket socket, ClientHandshake handshake) {
            send(socket, "{\"type\":\"hello\",\"protocol\":1,\"program\":\"test\",\"version\":\"1\",\"loginRequired\":true,"
                    + "\"fsmServer\":true}");
        }

        @Override
        public void onMessage(WebSocket socket, String message) {
            try {
                JsonNode request = mapper.readTree(message);
                String id = "{\"id\":" + request.path("id") + ",\"type\":";
                switch (request.path("request").asText()) {
                    case "login", "upload", "start", "restart" -> {
                        commands.add(request);
                        send(socket, id + switch (request.path("request").asText()) {
                            case "login" -> "\"ok\"}";
                            case "upload" -> "\"uploaded\",\"package\":\"light\",\"version\":1}";
                            default -> "\"run\",\"run\":1,\"package\":\"light\",\"version\":1,\"session\":1}";
                        });
                    }
                    case "snapshot" -> send(socket, id + "\"snapshot\",\"sequence\":0,\"sessions\":["
                            + (startedFile == null ? "" : "{\"session\":1,\"name\":\"light\",\"run\":7,\"phase\":\"running\","
                            + "\"activeStates\":[]}") + "]}");
                    case "runs" -> send(socket, id + "\"runs\",\"runs\":[" + (startedFile == null ? ""
                            : "{\"run\":7,\"name\":\"demo\",\"package\":" + mapper.writeValueAsString(startedFile)
                            + ",\"version\":1,\"session\":1,\"phase\":\"running\"}") + "]}");
                    case "packages" -> send(socket, id + "\"packages\",\"packages\":[]}");
                    default -> send(socket, id + "\"ok\"}");
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void onClose(WebSocket socket, int code, String reason, boolean remote) {
        }

        @Override
        public void onError(WebSocket socket, Exception e) {
        }

        @Override
        public void onStart() {
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static TraceClient createClient() throws Exception {
        CompletableFuture<TraceClient> client = new CompletableFuture<>();
        SwingUtilities.invokeAndWait(() -> client.complete(new TraceClient(false)));
        return client.get();
    }

    @Test(timeOut = 60000)
    public void waitsForServerAndStartsFile() throws Exception {
        Path folder = Files.createTempDirectory("fsm-trace-client");
        Path file = Files.writeString(folder.resolve("light.scxml"), "<scxml version='1.0'><state id='a'/></scxml>");
        int port = findFreePort();
        TraceClient client = createClient();
        SwingUtilities.invokeLater(() -> client.connectWhenAvailable("127.0.0.1:" + port, "secret",
                () -> client.uploadAndStart(file, "demo", "{\"x\":1}")));
        // The first attempts shall fail.
        Thread.sleep(1500);
        Server server = new Server(port);
        server.start();
        try {
            assertEquals(next(server).path("token").asText(), "secret");
            JsonNode upload = next(server);
            assertEquals(upload.path("package").asText(), "light");
            assertEquals(upload.path("main").asText(), "light.scxml");
            JsonNode start = next(server);
            assertEquals(start.path("request").asText(), "start");
            assertEquals(start.path("data").path("x").asInt(), 1);
            assertEquals(start.path("name").asText(), "demo");

            SwingUtilities.invokeAndWait(() -> {
                assertTrue(client.isReady());
                client.disconnect();
                assertFalse(client.isReady());
            });
        } finally {
            server.stop(1000);
            Files.delete(file);
            Files.delete(folder);
        }
    }

    /**
     * A new run would lose the name, and the old name can't be used as long as the old run is active.
     */
    @Test(timeOut = 60000)
    public void fileOfServerIsRestarted() throws Exception {
        Path file = Files.createTempFile("light", ".scxml");
        Server server = new Server(0);
        server.startedFile = file.toString();
        server.start();
        TraceClient client = createClient();
        try {
            while (server.getPort() == 0) {
                Thread.sleep(20);
            }
            for (String name : List.of("", "demo")) {
                SwingUtilities.invokeAndWait(() -> client.connectWhenAvailable("127.0.0.1:" + server.getPort(), "secret",
                        // At this time, the client doesn't know the name and file of the run yet.
                        () -> client.uploadAndStart(file, name, "")));
                assertEquals(next(server).path("request").asText(), "login");
                JsonNode restart = next(server);
                assertEquals(restart.path("request").asText(), "restart");
                assertEquals(restart.path("run").asInt(), 7);
                SwingUtilities.invokeAndWait(client::disconnect);
            }
        } finally {
            SwingUtilities.invokeAndWait(client::disconnect);
            server.stop(1000);
            Files.delete(file);
        }
    }

    @Test(timeOut = 60000)
    public void waitingCanBeStopped() throws Exception {
        int port = findFreePort();
        TraceClient client = createClient();
        SwingUtilities.invokeAndWait(() -> client.connectWhenAvailable("127.0.0.1:" + port, "secret", null));
        Thread.sleep(1500);
        SwingUtilities.invokeAndWait(client::disconnect);
        Server server = new Server(port);
        server.start();
        try {
            assertEquals(server.commands.poll(2, TimeUnit.SECONDS), null);
        } finally {
            server.stop(1000);
        }
    }

    private static JsonNode next(Server server) throws InterruptedException {
        JsonNode command = server.commands.poll(20, TimeUnit.SECONDS);
        assertTrue(command != null, "Request is missing");
        return command;
    }
}
