package com.bw.fsm.server;

import com.bw.fsm.Event;
import com.bw.fsm.ScxmlSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.bw.fsm.server.TestClient.json;
import static org.testng.Assert.*;

/**
 * Tests the trace server with real connections.
 */
public class TraceServerTest {

    private static final long TIMEOUT_NS = 20_000_000_000L;

    private TraceServer server;

    @BeforeClass
    public void startServer() throws IOException {
        server = new TraceServer(TestSessions.HISTORY, TraceServerOptions.local(0, null), TestSessions.FSM_SERVER);
    }

    @AfterClass
    public void stopServer() {
        server.close();
    }

    @DataProvider
    public Object[][] datamodels() {
        return new Object[][]{{"rfsm-expression"}, {"ecmascript"}};
    }

    /**
     * TestNG would compare only the order of the values, as nodes are iterable.
     */
    private static void assert_json(JsonNode actual, JsonNode expected) {
        if (!expected.equals(actual))
            fail("Expected " + expected + ", but got " + actual);
    }

    @Test
    public void sessionCanBeMonitored() throws Exception {
        final ScxmlSession session = TestSessions.start("""
                <state id='a'><transition event='never' target='end'/>
                <transition event='go' cond='1&lt;2' target='p'/></state>
                <parallel id='p'><history id='h'><transition target='p1'/></history>
                <state id='p1'><invoke id='i' src='other.scxml'/><state id='p11'/></state>
                <state id='p2'><transition event='stop.now' target='end'/></state></parallel>
                <final id='end'/>""");
        final int id = session.session_id;
        try (TestClient client = new TestClient(server)) {
            // The session needs some time to enter the first state.
            final long start = System.nanoTime();
            long sequence;
            while (true) {
                final JsonNode snapshot = client.request("{'id': 1, 'request': 'snapshot'}");
                assertEquals(snapshot.get("id").intValue(), 1);
                assertEquals(snapshot.get("type").textValue(), "snapshot");
                sequence = snapshot.get("sequence").longValue();
                final JsonNode status = find(snapshot.get("sessions"), "session", id);
                if (status.get("activeStates").size() == 1) {
                    assert_json(status, json("{'session': " + id
                            + ", 'name': 'test', 'phase': 'running', 'activeStates': ['a']}"));
                    break;
                }
                assertTrue(System.nanoTime() - start < TIMEOUT_NS);
                Thread.sleep(5);
            }

            final JsonNode model = client.request("{'request': 'model', 'session': " + id + "}").get("model");
            assert_json(model, json("""
                    {'name': 'test', 'datamodel': 'rfsm-expression', 'initial': ['a'], 'states': [
                      {'name': 'a', 'kind': 'state', 'transitions': [
                        {'events': ['never'], 'targets': ['end'], 'internal': false},
                        {'events': ['go'], 'condition': '1<2', 'targets': ['p'], 'internal': false}]},
                      {'name': 'p', 'kind': 'parallel', 'states': [
                        {'name': 'p1', 'kind': 'state', 'initial': ['p11'],
                          'invokes': [{'id': 'i', 'source': 'other.scxml'}],
                          'states': [{'name': 'p11', 'kind': 'state'}]},
                        {'name': 'p2', 'kind': 'state', 'transitions': [
                          {'events': ['stop.now'], 'targets': ['end'], 'internal': false}]},
                        {'name': 'h', 'kind': 'shallowHistory', 'transitions': [
                          {'events': [], 'targets': ['p1'], 'internal': false}]}]},
                      {'name': 'end', 'kind': 'final'}]}"""));

            assert_json(client.request("{'id': 2, 'request': 'subscribe', 'after': " + sequence + "}"),
                    json("{'id': 2, 'type': 'ok'}"));
            for (String event : List.of("go", "stop.now"))
                session.sender.enqueue(Event.new_simple(event));
            final List<String> entered = new ArrayList<>();
            boolean ended = false;
            while (!ended) {
                final JsonNode message = client.receive();
                assertEquals(message.get("type").textValue(), "traces");
                assertFalse(message.get("lost").booleanValue());
                for (JsonNode trace : message.get("records")) {
                    assertEquals(trace.get("sequence").longValue(), ++sequence);
                    if (trace.get("session").intValue() == id) {
                        if (trace.get("type").textValue().equals("stateEntered"))
                            entered.add(trace.get("state").textValue());
                        ended |= trace.get("type").textValue().equals("sessionEnded");
                    }
                }
            }
            assertEquals(entered, List.of("p", "p1", "p11", "p2", "end"));
        }
    }

    private static JsonNode find(JsonNode list, String key, int value) {
        for (JsonNode item : list) {
            if (item.path(key).asInt() == value)
                return item;
        }
        throw new AssertionError(value + " not found in " + list);
    }

    @Test(dataProvider = "datamodels")
    public void sessionCanBeControlled(String datamodel) throws Exception {
        final int id = TestSessions.start(datamodel, """
                <state id='a'><transition event='go' cond='_event.data.x[1] == 5' target='b'/></state>
                <state id='b'><transition event='text' cond='_event.data == "1+1"' target='c'/></state>
                <state id='c'/>""").session_id;
        // Requests and traces have own connections, so there are no traces between the responses.
        try (TestClient control = new TestClient(server); TestClient traces = new TestClient(server)) {
            traces.request("{'request': 'subscribe'}");
            // Texts are not evaluated.
            for (String[] step : new String[][]{{"go", "{'x': [null, 5]}", "b"}, {"text", "'1+1'", "c"}}) {
                assert_json(control.request("{'id': 1, 'request': 'sendEvent', 'session': " + id
                        + ", 'event': '" + step[0] + "', 'data': " + step[1] + "}"), json("{'id': 1, 'type': 'ok'}"));
                assert_json(traces.wait_for_trace(id, "externalEventReceived").get("event"),
                        json("{'name': '" + step[0] + "', 'eventType': 'external', 'data': " + step[1] + "}"));
                traces.wait_for_trace(id, t -> t.path("state").asText().equals(step[2]));
            }
            final String cancel = "{'id': 1, 'request': 'cancelSession', 'session': " + id + "}";
            assert_json(control.request(cancel), json("{'id': 1, 'type': 'ok'}"));
            assertFalse(traces.wait_for_trace(id, "sessionEnded").get("failed").booleanValue());
            for (String request : List.of(cancel, "{'id': 1, 'request': 'sendEvent', 'session': " + id + ", 'event': 'go'}")) {
                assert_json(control.request(request),
                        json("{'id': 1, 'type': 'error', 'message': 'Session " + id + " has already ended'}"));
            }
        }
    }

    /**
     * A client that has paused a session and another one that reads the traces.<br>
     * Event "inc" increments "n" and, with an internal event, "m". Event "later" increments only "m", by an internal
     * error event that is raised by a timer.
     */
    private final class PausedSession implements AutoCloseable {
        TestClient control = new TestClient(server);
        final TestClient traces = new TestClient(server);
        final int id;

        PausedSession(String datamodel) throws IOException {
            id = TestSessions.start(datamodel, """
                    <datamodel><data id='n' expr='0'/><data id='m' expr='0'/></datamodel>
                    <state id='a'><transition event='inc'><assign location='n' expr='n+1'/>
                    <raise event='internal'/></transition>
                    <transition event='internal'><assign location='m' expr='m+1'/></transition>
                    <transition event='later'>
                    <send event='x' target='#_scxml_99999' delay='10ms'/></transition>
                    <transition event='error.communication'>
                    <assign location='m' expr='m+1'/></transition></state>""").session_id;
            traces.request("{'request': 'subscribe'}");
            ok("pauseSession");
            wait_for("sessionPaused");
        }

        JsonNode request(String request) {
            return control.request("{'id': 5, 'request': '" + request + "', 'session': " + id + "}");
        }

        void ok(String request) {
            assert_json(request(request), json("{'id': 5, 'type': 'ok'}"));
        }

        void send(String event) {
            assert_json(control.request("{'request': 'sendEvent', 'session': " + id + ", 'event': '" + event + "'}"),
                    json("{'type': 'ok'}"));
        }

        JsonNode evaluate(String expression) {
            final ObjectNode request = JsonNodeFactory.instance.objectNode();
            request.put("id", 6).put("request", "evaluate").put("session", id).put("expression", expression);
            final JsonNode response = control.request(request);
            assertEquals(response.get("id").intValue(), 6);
            return response;
        }

        void assert_values(int n, int m) {
            assert_json(evaluate("[n, m]"), json("{'id': 6, 'type': 'result', 'value': [" + n + "," + m + "]}"));
        }

        void wait_for(String trace) {
            traces.wait_for_trace(id, trace);
        }

        String phase() {
            return find(control.request("{'request': 'snapshot'}").get("sessions"), "session", id).get("phase").textValue();
        }

        @Override
        public void close() {
            control.close();
            traces.close();
        }
    }

    @Test(dataProvider = "datamodels")
    public void pausedSessionHandlesEventsInSteps(String datamodel) throws Exception {
        try (PausedSession session = new PausedSession(datamodel)) {
            assertEquals(session.phase(), "paused");
            for (int i = 0; i < 4; ++i)
                session.send("inc");
            Thread.sleep(50);
            session.assert_values(0, 0);
            for (int step = 1; step <= 2; ++step) {
                session.ok("stepSession");
                // The internal event belongs to the step.
                session.wait_for("internalEventReceived");
                Thread.sleep(50);
                session.assert_values(step, step);
            }
            session.ok("resumeSession");
            session.wait_for("sessionResumed");
            assertEquals(session.phase(), "running");
            for (int i = 0; i < 2; ++i)
                session.wait_for("internalEventReceived");
            session.assert_values(4, 4);
            assert_json(session.request("stepSession"),
                    json("{'id': 5, 'type': 'error', 'message': 'Session " + session.id + " is not paused'}"));
        }
    }

    @Test
    public void stepWaitsForTheNextEvent() throws Exception {
        try (PausedSession session = new PausedSession("rfsm-expression")) {
            session.ok("stepSession");
            session.send("later");
            session.wait_for("externalEventReceived");
            // The delayed error event is not part of the step.
            session.wait_for("internalEventSent");
            Thread.sleep(100);
            session.assert_values(0, 0);
            session.ok("stepSession");
            session.wait_for("internalEventReceived");
            session.assert_values(0, 1);
        }
    }

    @Test(dataProvider = "datamodels")
    public void expressionsAreEvaluatedWithoutSideEffectsOfErrors(String datamodel) throws Exception {
        try (PausedSession session = new PausedSession(datamodel)) {
            assertEquals(session.evaluate("'a' + 'b'").get("value").textValue(), "ab");
            assertTrue(session.evaluate("In('a')").get("value").booleanValue());
            for (String expression : List.of("1 +", "unknown.x")) {
                final JsonNode response = session.evaluate(expression);
                assertEquals(response.get("type").textValue(), "error", expression + ": " + response);
            }
            session.evaluate("n = 7");
            session.assert_values(7, 0);
            session.ok("resumeSession");
            session.assert_values(7, 0);
            session.send("inc");
            // An error event would be the first one.
            assertEquals(session.traces.wait_for_trace(session.id, "internalEventSent").get("event").get("name").textValue(),
                    "internal");
        }
    }

    @Test
    public void pausedSessionCanBeCancelled() throws Exception {
        try (PausedSession session = new PausedSession("rfsm-expression")) {
            session.ok("cancelSession");
            session.wait_for("sessionEnded");
            assertEquals(session.phase(), "ended");
            for (String request : List.of("pauseSession", "resumeSession", "stepSession"))
                assertEquals(session.request(request).get("type").textValue(), "error");
            assertEquals(session.evaluate("1").get("type").textValue(), "error");
        }
        // Events that are waiting are skipped.
        try (PausedSession session = new PausedSession("rfsm-expression")) {
            session.send("inc");
            session.ok("cancelSession");
            assertEquals(session.traces.wait_for_trace(session.id, t ->
                            List.of("externalEventReceived", "stateExited").contains(t.get("type").textValue()))
                    .path("event").path("name").asText(), "error.platform.cancel");
        }
    }

    @Test
    public void sessionContinuesIfTheClientDisconnects() throws Exception {
        try (PausedSession session = new PausedSession("rfsm-expression")) {
            session.send("inc");
            session.control.close();
            session.control = new TestClient(server);
            session.wait_for("sessionResumed");
            session.wait_for("internalEventReceived");
            session.assert_values(1, 1);
        }
    }

    @Test
    public void illegalRequestsAreRejected() {
        try (TestClient client = new TestClient(server)) {
            for (String request : List.of("{", "[]", "{} {}", "{\"request\": 5}", "{\"request\": \"x\"}",
                    "{\"id\": \"a\", \"request\": \"snapshot\"}", "{\"request\": \"login\"}",
                    "{\"request\": \"model\"}", "{\"request\": \"model\", \"session\": -1}",
                    "{\"request\": \"model\", \"session\": 1.5}", "{\"request\": \"model\", \"session\": 99999999999}",
                    "{\"request\": \"upload\", \"package\": \"x\", \"main\": \"m\", \"files\": {\"m\": 1}}",
                    "{\"request\": \"start\", \"package\": \"x\", \"data\": 1}")) {
                client.send(request);
                final JsonNode response = client.receive();
                assertEquals(response.get("type").textValue(), "error", request);
                assertTrue(response.get("message").textValue().startsWith("Illegal request: "), response.toString());
            }
            assertEquals(client.request("{'request': 'subscribe', 'after': 1000000000}").get("message").textValue(),
                    "Unknown sequence 1000000000");
            assert_json(client.request("{'id': 3, 'request': 'model', 'session': 999999}"),
                    json("{'id': 3, 'type': 'error', 'message': 'Unknown session 999999'}"));
        }
    }

    @Test
    public void tokenIsRequired() throws IOException {
        try (TraceServer protected_server = new TraceServer(new TraceHistory(10), TraceServerOptions.local(0, "secret"), null);
             TestClient client = new TestClient(protected_server, "secret")) {
            final String snapshot = "{'request': 'snapshot'}";
            assertEquals(client.request(snapshot).get("message").textValue(), "Login required");
            assertEquals(client.request("{'request': 'login', 'token': 'Secret'}").get("message").textValue(), "Wrong token");
            assertEquals(client.request(snapshot).get("type").textValue(), "error");
            assertEquals(client.request("{'request': 'login', 'token': 'secret'}").get("type").textValue(), "ok");
            assertEquals(client.request(snapshot).get("type").textValue(), "snapshot");
            assertEquals(client.request("{'request': 'runs'}").get("message").textValue(),
                    "This program can't start uploaded FSMs");
        }
    }

    /**
     * Sends the handshake of a browser and returns the first line of the response, null if there is none.
     */
    private static String handshake(TraceServer server, String origin) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", server.get_address().getPort())) {
            socket.setSoTimeout(20_000);
            socket.getOutputStream().write(("GET / HTTP/1.1\r\nHost: 127.0.0.1\r\nUpgrade: websocket\r\n"
                    + "Connection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"
                    + "Sec-WebSocket-Version: 13\r\nOrigin: " + origin + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII)).readLine();
        }
    }

    @Test
    public void unknownWebPagesAreRejected() throws IOException {
        final TraceServerOptions local = TraceServerOptions.local(0, null);
        final TraceServerOptions options =
                new TraceServerOptions(local.address(), null, List.of("http://localhost:8080"));
        try (TraceServer origin_server = new TraceServer(new TraceHistory(10), options, null)) {
            assertTrue(handshake(origin_server, "http://localhost:8080").startsWith("HTTP/1.1 101"));
            for (String origin : List.of("http://example.com", "null", "", "http://localhost:80")) {
                final String response = handshake(origin_server, origin);
                assertTrue(response != null && response.startsWith("HTTP/1.1 4"), origin + ": " + response);
            }
        }
    }

    @Test
    public void tokenIsNeededForOtherComputers() {
        for (String address : List.of("0.0.0.0", "::")) {
            final TraceServerOptions options =
                    new TraceServerOptions(new InetSocketAddress(address, 0), null, List.of());
            assertThrows(IllegalArgumentException.class, () -> new TraceServer(new TraceHistory(1), options, null));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new TraceServer(new TraceHistory(1), TraceServerOptions.local(0, ""), null));
    }

    @Test
    public void usedPortIsReported() {
        final TraceServerOptions options = TraceServerOptions.local(server.get_address().getPort(), null);
        final IOException e = expectThrows(IOException.class, () -> new TraceServer(new TraceHistory(1), options, null));
        assertTrue(e.getMessage().contains("" + server.get_address().getPort()), e.getMessage());
    }

    /**
     * A client that doesn't read must neither block the sessions nor other clients.
     */
    @Test
    public void slowClientDoesNotBlock() throws Exception {
        final int count = 200_000;
        final TraceHistory history = new TraceHistory(1000);
        try (TraceServer slow_server = new TraceServer(history, TraceServerOptions.local(0, null), null);
             TestClient slow = new TestClient(slow_server); TestClient fast = new TestClient(slow_server)) {
            for (TestClient client : List.of(slow, fast))
                client.request("{'request': 'subscribe'}");
            final long[] duration = {0};
            final Thread writer = new Thread(() -> {
                final long start = System.nanoTime();
                for (int i = 0; i < count; ++i)
                    history.enter_state(1, "state_" + i);
                duration[0] = System.nanoTime() - start;
            });
            writer.start();
            read_all(fast, count);
            writer.join();
            System.out.println(count + " traces in " + duration[0] / 1_000_000 + " ms");
            assertTrue(duration[0] < TIMEOUT_NS);
            // The slow client can continue, but it lost some traces.
            assertTrue(read_all(slow, count));
        }
    }

    /**
     * Returns true if some traces were lost.
     */
    private static boolean read_all(TestClient client, int count) {
        boolean lost = false;
        long last = 0;
        while (last < count) {
            final JsonNode message = client.receive();
            final JsonNode records = message.get("records");
            assertEquals(message.get("lost").booleanValue(), records.get(0).get("sequence").longValue() > last + 1);
            lost |= message.get("lost").booleanValue();
            last = records.get(records.size() - 1).get("sequence").longValue();
        }
        return lost;
    }

    @Test
    public void connectionsEndWithTheServer() throws IOException {
        final TraceServer closed = new TraceServer(new TraceHistory(10), TraceServerOptions.local(0, null), null);
        final TestClient client = new TestClient(closed);
        closed.close();
        client.wait_for_close();
        assertThrows(IOException.class, () -> new Socket("127.0.0.1", closed.get_address().getPort()).close());
    }

    @Test
    public void numberOfConnectionsIsLimited() throws IOException {
        final List<TestClient> clients = new ArrayList<>();
        try (TraceServer limited = new TraceServer(new TraceHistory(10), TraceServerOptions.local(0, null), null)) {
            for (int i = 0; i < 16; ++i)
                clients.add(new TestClient(limited));
            assertThrows(RuntimeException.class, () -> new TestClient(limited));
            // The others are not affected.
            assertEquals(clients.get(0).request("{'request': 'snapshot'}").get("type").textValue(), "snapshot");
        } finally {
            clients.forEach(TestClient::close);
        }
    }

    private static String document(String content) {
        return TestSessions.scxml("rfsm-expression", content);
    }

    private static ObjectNode upload(String name, String... files) {
        final ObjectNode request = JsonNodeFactory.instance.objectNode();
        request.put("id", 1).put("request", "upload").put("package", name).put("main", files[0]);
        final ObjectNode contents = request.putObject("files");
        for (int i = 0; i < files.length; i += 2)
            contents.put(files[i], files[i + 1]);
        return request;
    }

    /**
     * Waits until all sessions of the run have the expected active states, in the order they were started.
     */
    private static List<JsonNode> wait_for_states(TestClient client, JsonNode run, String expected) throws InterruptedException {
        final long start = System.nanoTime();
        while (true) {
            final List<JsonNode> sessions = new ArrayList<>();
            for (JsonNode session : client.request("{'request': 'snapshot'}").get("sessions")) {
                if (run.get("run").equals(session.get("run")))
                    sessions.add(session);
            }
            final String states = sessions.stream().map(s -> s.get("activeStates").toString()).toList().toString();
            if (states.replace("\"", "").equals(expected))
                return sessions;
            assertTrue(System.nanoTime() - start < TIMEOUT_NS, states);
            Thread.sleep(5);
        }
    }

    @Test
    public void packagesCanBeUploadedAndStarted() throws Exception {
        final String main = "<datamodel><data id='n' expr='1'/></datamodel>"
                + "<state id='%s'><invoke src='sub/child.scxml' id='c'/></state>";
        final String child = document("<state id='child'/>");
        final JsonNode first;
        final JsonNode second;
        try (TestClient client = new TestClient(server)) {
            // Nothing is stored if there is some error.
            final JsonNode rejected = client.request(upload("p", "main.scxml", document(main.formatted("one"))));
            assertEquals(rejected.get("type").textValue(), "error");
            assertEquals(rejected.get("message").textValue(), "Package 'p' was rejected");
            assertEquals(rejected.get("errors").size(), 1, rejected.toString());
            final String start = "{'id': 2, 'request': 'start', 'name': 'bernd', 'package': 'p', 'data': {'n': 5}}";
            assertEquals(client.request(start).get("message").textValue(), "Unknown package 'p'");

            assert_json(client.request(upload("p", "main.scxml", document(main.formatted("one")), "sub/child.scxml", child)),
                    json("{'id': 1, 'type': 'uploaded', 'package': 'p', 'version': 1}"));
            first = client.request(start);
            assertEquals(first.get("type").textValue(), "run", first.toString());
            assertEquals(first.get("name").textValue(), "bernd");
            assertEquals(client.request(start).get("message").textValue(), "The name 'bernd' is already used");
            assertEquals(first.get("version").intValue(), 1);
            assertEquals(first.get("phase").textValue(), "running");
            final List<JsonNode> sessions = wait_for_states(client, first, "[[one], [child]]");
            assert_json(sessions.get(0).get("session"), first.get("session"));
            assert_json(sessions.get(1).get("parent"), first.get("session"));
            assertEquals(client.request("{'request': 'evaluate', 'session': " + first.get("session")
                    + ", 'expression': 'n'}").get("value").intValue(), 5);

            assertEquals(client.request(upload("p", "main.scxml", document(main.formatted("two")), "sub/child.scxml", child))
                    .get("version").intValue(), 2);
            assertTrue(client.request("{'request': 'packages'}").get("packages").toString()
                    .contains("{\"name\":\"p\",\"version\":2}"));
            final String restart = "{'request': 'restart', 'run': " + first.get("run") + "}";
            second = client.request(restart);
            assertEquals(second.get("type").textValue(), "run", second.toString());
            assertEquals(second.get("name").textValue(), "bernd");
            assertEquals(second.get("version").intValue(), 2);
            wait_for_states(client, second, "[[two], [child]]");
            wait_for_states(client, first, "[[], []]");
            // Is already restarted.
            assertEquals(client.request(restart).get("type").textValue(), "error");
        }
        // The run doesn't depend on the client.
        try (TestClient client = new TestClient(server)) {
            final JsonNode runs = client.request("{'request': 'runs'}").get("runs");
            assertEquals(find(runs, "run", first.get("run").intValue()).get("phase").textValue(), "ended");
            assertEquals(find(runs, "run", second.get("run").intValue()).get("phase").textValue(), "running");
            final String stop = "{'request': 'stop', 'run': " + second.get("run") + "}";
            assert_json(client.request(stop), json("{'type': 'ok'}"));
            wait_for_states(client, second, "[[], []]");
            assertEquals(client.request(stop).get("type").textValue(), "error");
        }
    }

    /**
     * A client can send the next request without waiting for the response.
     */
    @Test
    public void serverRequestsAreHandledInOrder() {
        try (TestClient client = new TestClient(server)) {
            // Larger than a normal frame.
            client.send(upload("order", "m", document("<!--" + "x".repeat(2_000_000) + "--><final id='f'/>")));
            client.send(json("{'id': 2, 'request': 'start', 'package': 'order'}"));
            client.send(json("{'id': 3, 'request': 'start', 'package': 'order', 'version': 2}"));
            for (String expected : List.of("1 uploaded", "2 run", "3 error")) {
                final JsonNode response = client.receive();
                assertEquals(response.get("id") + " " + response.get("type").textValue(), expected, response.toString());
            }
        }
    }

    @Test
    public void tooLargeRequestsCloseTheConnection() {
        try (TestClient client = new TestClient(server)) {
            try {
                client.send("x".repeat(17 * 1024 * 1024));
            } catch (RuntimeException e) {
                // Possibly closed before everything is sent.
            }
            client.wait_for_close();
        }
    }
}
