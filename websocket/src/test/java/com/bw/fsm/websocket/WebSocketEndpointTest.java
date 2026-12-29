package com.bw.fsm.websocket;

import com.bw.fsm.AccessLimits;
import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.FsmPackage;
import com.bw.fsm.FsmServer;
import com.bw.fsm.RequestException;
import com.bw.fsm.ScxmlSession;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.eventIoProcessor.RemoteAddress;
import com.bw.fsm.eventIoProcessor.RemoteServer;
import com.bw.fsm.eventIoProcessor.RemoteTarget;
import com.bw.fsm.tracer.TraceMode;
import org.testng.annotations.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.bw.fsm.websocket.TestProgram.*;
import static org.testng.Assert.*;

/**
 * Tests the exchange of events between programs.
 */
public class WebSocketEndpointTest {

    private static ServerSocket create_socket() throws IOException {
        return new ServerSocket(0, 10, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
    }

    @Test
    public void sessions_of_other_programs_can_answer() throws IOException {
        for (TestProgram light : servers()) {
            try (light; TestProgram client = client(); TestProgram server = server(); TestProgram local = local_server()) {
                light.start("light", ECHO);
                light.start("ecma", "ecmascript", ECHO);
                for (TestProgram program : List.of(client, server, local)) {
                    assert_passes(program.start("a", ping(light.address("light"))));
                    // The connection can be used again.
                    assert_passes(program.start("b", ping(light.address("light"))));
                    assert_passes(program.start("c", "ecmascript", ping(light.address("ecma"))));
                }
            }
        }
    }

    /**
     * A program can be reached by both kinds of connections.
     */
    @Test
    public void port_and_domain_socket_can_be_combined() throws IOException {
        final Path path = create_path();
        final var local = WebSocketOptions.local(0, null);
        final String local_address = new RemoteAddress(RemoteServer.unix(path), RemoteTarget.parse("light")).toString();
        try (TestProgram light = new TestProgram(new WebSocketOptions(local.address(), path, null, null, List.of(),
                local.timeout())); TestProgram program = client()) {
            light.start("light", ECHO);
            assertTrue(Files.exists(path, LinkOption.NOFOLLOW_LINKS));
            assertTrue(light.address("light").startsWith("ws://127.0.0.1:"));
            for (String address : List.of(light.address("light"), local_address)) {
                assert_passes(program.start("a", ping(address)), address);
                assert_passes(light.start("a", ping(address)), address);
            }
        }
        assertFalse(Files.exists(path, LinkOption.NOFOLLOW_LINKS));
        try (TestProgram program = client()) {
            assert_passes(program.start("a", failing(local_address)));
        }
    }

    /**
     * Only a socket that nobody uses is replaced.
     */
    @Test
    public void files_in_use_are_not_replaced() throws IOException {
        final Path path = create_path();
        Files.createFile(path);
        assertThrows(IOException.class, () -> new TestProgram(WebSocketOptions.local(path, null)));
        assertTrue(Files.exists(path));
        Files.delete(path);

        // Like a program that was killed: Java doesn't remove the file.
        ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(path)).close();
        assertTrue(Files.exists(path, LinkOption.NOFOLLOW_LINKS));
        try (TestProgram light = new TestProgram(WebSocketOptions.local(path, null)); TestProgram program = client()) {
            light.start("light", ECHO);
            assertThrows(IOException.class, () -> new TestProgram(WebSocketOptions.local(path, null)));
            assert_passes(program.start("a", ping(light.address("light"))));
            if (Files.getFileStore(path.getParent()).supportsFileAttributeView("posix"))
                assertEquals(PosixFilePermissions.toString(Files.getPosixFilePermissions(path)), "rw-------");
        }
        assertFalse(Files.exists(path, LinkOption.NOFOLLOW_LINKS));
    }

    /**
     * Domain sockets have no WebSocket frames, only the size and the text of each message.
     */
    @Test
    public void domain_sockets_reject_illegal_messages() throws Exception {
        final Path path = create_path();
        try (TestProgram light = new TestProgram(WebSocketOptions.local(path, null))) {
            final ScxmlSession session = light.start("light", "<state id='s'><transition event='next' target='pass'/></state>");
            try (SocketChannel socket = connect(path)) {
                assertTrue(receive(socket).contains("hello"));
                send(socket, "x");
                assertTrue(receive(socket).contains("\"error\""));
                assertEquals(socket.read(ByteBuffer.allocate(1)), -1);
            }
            try (SocketChannel socket = connect(path)) {
                receive(socket);
                socket.write(ByteBuffer.wrap(new byte[]{-1, -1, -1, -1}));
                assertTrue(receive(socket).contains("too large"));
            }
            try (SocketChannel socket = connect(path)) {
                receive(socket);
                send(socket, "{\"type\":\"login\",\"version\":1,\"program\":\"c1\"}");
                assertTrue(receive(socket).contains("welcome"));
                send(socket, "{'type':'event','id':1,'target':'light','origin':'ws:///_scxml/c1/1','name':'next'}"
                        .replace('\'', '"'));
                assertEquals(receive(socket), "{\"type\":\"ok\",\"id\":1}");
            }
            assert_passes(session);
        }
    }

    private static SocketChannel connect(Path path) throws IOException {
        return SocketChannel.open(UnixDomainSocketAddress.of(path));
    }

    private static void send(SocketChannel socket, String message) throws IOException {
        final byte[] text = message.getBytes(StandardCharsets.UTF_8);
        socket.write(ByteBuffer.allocate(4 + text.length).putInt(text.length).put(text).flip());
    }

    private static String receive(SocketChannel socket) throws IOException {
        final ByteBuffer text = ByteBuffer.allocate(read(socket, 4).getInt());
        return StandardCharsets.UTF_8.decode(read(socket, text.capacity())).toString();
    }

    private static ByteBuffer read(SocketChannel socket, int size) throws IOException {
        final ByteBuffer buffer = ByteBuffer.allocate(size);
        while (buffer.hasRemaining())
            assertTrue(socket.read(buffer) >= 0, "Unexpected end");
        return buffer.flip();
    }

    @Test
    public void answers_reach_the_right_session() throws IOException {
        try (TestProgram light = server(); TestProgram program = client()) {
            light.start("light", ECHO);
            final List<ScxmlSession> sessions = new ArrayList<>();
            for (int i = 0; i < 20; ++i) {
                sessions.add(program.start("same", """
                        <state id='s'><onentry><send event='ping' target='@'><param name='n' expr='#'/></send></onentry>
                          <transition event='pong' cond='_event.data.d.n==#' target='pass'/>
                          <transition event='*' target='fail'/></state>"""
                        .replace("@", light.address("light")).replace("#", String.valueOf(i))));
            }
            sessions.forEach(TestProgram::assert_passes);
        }
    }

    @Test
    public void own_addresses_are_delivered_directly() throws IOException {
        try (TestProgram program = server(); TestProgram without_port = client()) {
            ScxmlSession echo = program.start("light", ECHO);
            for (String address : List.of(program.address("light"), program.endpoint.get_location(echo.session_id)))
                assert_passes(program.start("a", ping(address)), address);
            for (String address : List.of(program.address("other"), program.address("_scxml/other/1")))
                assert_passes(program.start("a", failing(address)), address);
            // Without a port, the location can also be used.
            echo = without_port.start("light", ECHO);
            final String address = without_port.endpoint.get_location(echo.session_id);
            assertTrue(address.startsWith("ws:///_scxml/"), address);
            assert_passes(without_port.start("a", ping(address)));
        }
    }

    /**
     * Names of packages and runs stay the same if a run is started again, session addresses don't.
     */
    @Test
    public void runs_are_addressed_by_name() throws IOException, RequestException, InterruptedException {
        try (TestProgram light = server(); TestProgram program = client()) {
            final FsmServer server = new FsmServer(light.executor, new ActionWrapper(), TraceMode.NONE);
            server.upload("traffic light", new FsmPackage("main.scxml", Map.of("main.scxml",
                    "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' name='other' datamodel='rfsm-expression'>"
                            + ECHO + "<final id='pass'/></scxml>")));
            final String address = light.address("traffic%20light");
            var run = server.start("traffic light", null, List.of());
            final String old_location = light.endpoint.get_location(run.session());
            assert_passes(program.start("a", ping(address)));
            run = server.restart(run.run(), null, List.of());
            assert_passes(program.start("a", ping(address)));
            assert_passes(program.start("a", failing(old_location)));
            // All runs can be reached, also from inside of the program.
            assert_passes(light.start("a", ping(address)));

            var bernd = server.start("bernd", "traffic light", null, List.of());
            assert_passes(program.start("a", ping(light.address("bernd"))));
            bernd = server.restart(bernd.run(), null, List.of());
            assert_passes(program.start("a", ping(light.address("bernd"))));
            assertThrows(RequestException.class, () -> server.start("bernd", "traffic light", null, List.of()));

            final var second = server.start("traffic light", null, List.of());
            assert_passes(program.start("a", failing(address)));
            for (int id : new int[]{run.run(), bernd.run(), second.run()})
                server.stop(id);
            assert_passes(program.start("a", failing(light.address("bernd"))));
        }
    }

    /**
     * Uploads an FSM and waits until it enters its final state.
     */
    private static void assert_uploaded_passes(TestProgram program, AccessLimits limits, String content)
            throws Exception {
        final CompletableFuture<String> result = new CompletableFuture<>();
        final ActionWrapper actions = new ActionWrapper();
        actions.add_action("report", (arguments, global) -> {
            result.complete(arguments.get(0).toString());
            return Data.Null.NULL;
        });
        final FsmServer server = new FsmServer(program.executor, actions, TraceMode.NONE, limits);
        final String end = "<final id='%1$s'><onentry><script>report('%1$s')</script></onentry></final>";
        server.upload("p", new FsmPackage("main.scxml", Map.of("main.scxml",
                "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' datamodel='rfsm-expression'>"
                        + content + String.format(end, "pass") + String.format(end, "fail") + "</scxml>")));
        server.start("p", null, List.of());
        assertEquals(result.get(30, TimeUnit.SECONDS), "pass");
    }

    @Test
    public void targets_of_uploaded_fsms_are_limited() throws Exception {
        for (TestProgram light : servers()) {
            try (light; TestProgram program = client()) {
                light.start("light", ECHO);
                // Programs on the same computer
                assert_uploaded_passes(program, AccessLimits.STRICT, ping(light.address("light")));
            }
        }
        final String start = "ws://127.0.0.1:";
        try (TestProgram light = server(); TestProgram program = client()) {
            light.start("light", ECHO);
            // Not recognized as local, so it is handled like another computer.
            final String other = light.address("light").replace(start, "ws://[::ffff:127.0.0.1]:");
            assert_uploaded_passes(program, AccessLimits.STRICT, failing(other));
            final String server = other.substring(0, other.lastIndexOf('/'));
            assert_uploaded_passes(program, new AccessLimits(List.of(), List.of(), List.of(server)), ping(other));
            assert_uploaded_passes(program, AccessLimits.UNLIMITED, ping(other));
            // The connection of the others can't be used.
            assert_uploaded_passes(program, AccessLimits.STRICT, failing(other));
        }
    }

    /**
     * Answers use the connection of the other program, its address doesn't matter.
     */
    @Test
    public void uploaded_fsms_can_always_answer() throws Exception {
        final InetAddress localhost = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        try (TestProgram light = server(); TestProgram program = new TestProgram(new WebSocketOptions(
                new InetSocketAddress(localhost, 0), null, "other.invalid", null, List.of(), WebSocketOptions.DEFAULT_TIMEOUT))) {
            final FsmServer server = new FsmServer(light.executor, new ActionWrapper(), TraceMode.NONE);
            server.upload("light", new FsmPackage("main.scxml", Map.of("main.scxml",
                    "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' datamodel='rfsm-expression'>"
                            + ECHO + "<final id='pass'/></scxml>")));
            server.start("light", null, List.of());
            assertTrue(program.endpoint.get_location(1).startsWith("ws://other.invalid:"));
            assert_passes(program.start("a", ping(light.address("light"))));
        }
    }

    @Test
    public void unreachable_sessions_are_reported() throws Exception {
        final int unused_port;
        try (ServerSocket socket = create_socket()) {
            unused_port = socket.getLocalPort();
        }
        try (TestProgram light = server(); TestProgram program = client()) {
            light.start("twice", ECHO);
            light.start("twice", ECHO);
            final ScxmlSession ended = light.start("ended", "<state id='s'><transition target='pass'/></state>");
            ended.thread.join();
            final Map<String, ScxmlSession> sessions = new java.util.LinkedHashMap<>();
            for (String address : List.of(light.address("missing"), light.address("twice"), light.address("ended"),
                    light.endpoint.get_location(ended.session_id),
                    // From a previous start of the program.
                    light.address("_scxml/0123456789abcdef/1"), "ws:///_scxml/0123456789abcdef/1",
                    "ws://127.0.0.1:" + unused_port + "/x", "ws://host.invalid:1/x", "ws://my_host:1/x",
                    "ws+unix:///missing/fsm.sock:/x"))
                sessions.put(address, program.start("a", failing(address)));
            sessions.forEach((address, session) -> assert_passes(session, address));
        }
    }

    @Test
    public void illegal_targets_are_errors_of_the_fsm() throws IOException {
        try (TestProgram program = server()) {
            program.start("light", ECHO);
            for (String[] test : new String[][]{{"ws://h/", "e"}, {"ws:///light", "e"}, {"wss://h/light", "e"},
                    {"ws://h:x/light", "e"}, {"ws+unix:///x.sock/light", "e"},
                    // Only used internally.
                    {program.address("light"), "error.platform.cancel"}}) {
                assert_passes(program.start("a", String.format("""
                        <state id='s'><onentry><send event='%s' target='%s'/></onentry>
                          <transition event='error.execution' target='pass'/>
                          <transition event='*' target='fail'/></state>""", test[1], test[0])), test[0]);
            }
        }
    }

    @Test
    public void token_is_needed_if_it_is_set() throws IOException {
        for (WebSocketOptions options : List.of(WebSocketOptions.local(0, "secret"),
                WebSocketOptions.local(create_path(), "secret"))) {
            try (TestProgram light = new TestProgram(options);
                 TestProgram program = new TestProgram(WebSocketOptions.without_port("secret"));
                 TestProgram without = client();
                 TestProgram wrong = new TestProgram(WebSocketOptions.without_port("wrong"))) {
                light.start("light", ECHO);
                assert_passes(program.start("a", ping(light.address("light"))));
                assert_passes(without.start("a", failing(light.address("light"))));
                assert_passes(wrong.start("a", failing(light.address("light"))));
            }
        }

        // Without a token only local programs are allowed.
        final var address = new InetSocketAddress("0.0.0.0", 0);
        for (String token : new String[]{null, ""}) {
            assertThrows(IllegalArgumentException.class, () -> new TestProgram(
                    new WebSocketOptions(address, null, null, token, List.of(), WebSocketOptions.DEFAULT_TIMEOUT)));
        }
        try (TestProgram program = new TestProgram(
                new WebSocketOptions(address, null, "MyHost", "secret", List.of(), WebSocketOptions.DEFAULT_TIMEOUT))) {
            final String start = "ws://myhost:" + program.endpoint.get_address().getPort() + "/_scxml/";
            assertTrue(program.endpoint.get_location(1).startsWith(start));
        }
    }

    /**
     * Sends and receives many events at the same time.
     */
    @Test
    public void events_keep_their_order() throws IOException {
        final String counter = """
                <datamodel><data id='n' expr='0'/><data id='i' expr='0'/><data id='text' expr="'#'"/></datamodel>
                <state id='s'><transition event='n' cond='_event.data.i != n' target='fail'/>
                  <transition event='n' cond='n == 899' target='pass'/>
                  <transition event='n'><assign location='n' expr='n + 1'/></transition>
                  <transition event='error' target='fail'/>
                  <state id='wait'><transition event='go' target='send'/></state>
                  <state id='send'>
                    <transition cond='i &lt;= 899'><send event='n' target='@'>
                      <param name='i' expr='i'/><param name='text' expr='text'/></send>
                      <assign location='i' expr='i + 1'/></transition>
                    <transition target='idle'/></state><state id='idle'/></state>""".replace("#", "x".repeat(2000));
        final List<TestProgram> others = servers();
        for (TestProgram a : servers()) {
            try (a; TestProgram b = others.get(a.endpoint.get_address() == null ? 1 : 0)) {
                final ScxmlSession session_a = a.start("a", counter.replace("@", b.address("b")));
                final ScxmlSession session_b = b.start("b", counter.replace("@", a.address("a")));
                session_a.sender.enqueue(Event.new_simple("go"));
                session_b.sender.enqueue(Event.new_simple("go"));
                assert_passes(session_a);
                assert_passes(session_b);
            }
        }
    }

    @Test
    public void last_events_are_sent_before_the_program_ends() throws IOException {
        for (TestProgram light : servers()) {
            try (light) {
                final ScxmlSession waiting = light.start("light",
                        "<state id='s'><transition event='bye' target='pass'/></state>");
                try (TestProgram program = client()) {
                    assert_passes(program.start("a", String.format("<state id='s'><transition target='pass'>"
                            + "<send event='bye' target='%s'/></transition></state>", light.address("light"))));
                }
                assert_passes(waiting);
            }
        }
    }

    /**
     * An error handler that sends events to its own session must not restart the limit for errors.
     */
    @Test
    public void endless_error_loops_end() throws Exception {
        try (TestProgram program = server()) {
            final ScxmlSession session = program.start("loop", """
                    <datamodel><data id='n' expr='0'/></datamodel><state id='s'>
                      <onentry><assign location='unknown.a' expr='1'/></onentry>
                      <transition event='error.execution' target='s'>
                        <assign location='n' expr='n + 1'/><send event='x'/></transition>
                      <transition event='x'><assign location='unknown.a' expr='1'/></transition>
                      <transition event='check' cond='n &lt; 30' target='pass'/>
                      <transition event='check' target='fail'/></state>""");
            Thread.sleep(300);
            session.sender.enqueue(Event.new_simple("check"));
            assert_passes(session);
        }
    }

    @Test
    public void missing_confirmations_are_reported() throws Exception {
        final var options = new WebSocketOptions(null, null, null, null, List.of(), Duration.ofMillis(500));
        try (SilentServer silent = new SilentServer(); TestProgram program = new TestProgram(options)) {
            final String address = "ws://127.0.0.1:" + silent.getPort() + "/x";
            // The connection ends.
            silent.close_after_event = true;
            assert_passes(program.start("a", failing(address)));
            // The next event opens a new connection.
            silent.close_after_event = false;
            assert_passes(program.start("a", failing(address)));
            assertEquals(silent.events.get(), 2);
        }
        // No WebSocket at all.
        try (ServerSocket socket = create_socket(); TestProgram program = new TestProgram(options)) {
            assert_passes(program.start("a", failing("ws://127.0.0.1:" + socket.getLocalPort() + "/x")));
        }
    }

    @Test
    public void web_pages_and_illegal_messages_are_rejected() throws Exception {
        final var local = WebSocketOptions.local(0, null);
        final var options = new WebSocketOptions(local.address(), null, null, null, List.of("http://good"), local.timeout());
        try (TestProgram light = new TestProgram(options)) {
            final ScxmlSession session = light.start("light", """
                    <state id='s'><transition event='next' target='pass'/>
                      <transition event='*' target='fail'/></state>""");
            for (String origin : List.of("http://bad", "null", "http://localhost.bad", "http://localhost:80.bad", "ftp://localhost"))
                assertFalse(new RawClient(light.address(""), origin).connect(), origin);
            // Pages of local servers are always allowed.
            for (String origin : List.of("http://localhost", "https://localhost:8080", "http://127.0.0.1:8080", "http://[::1]:80")) {
                final RawClient local_page = new RawClient(light.address(""), origin);
                assertTrue(local_page.connect(), origin);
                local_page.closeBlocking();
            }
            final RawClient page = new RawClient(light.address(""), "http://good");
            assertTrue(page.connect());
            page.closeBlocking();

            final String event = "{'type':'event','id':%d,'target':'light','origin':'%s','name':'%s'}".replace('\'', '"');
            final String own = "ws:///_scxml/c1/1";
            // Without login
            RawClient client = new RawClient(light.address(""), null);
            assertTrue(client.connect());
            assertTrue(client.receive().contains("hello"));
            client.send(String.format(event, 1, own, "bad"));
            assertTrue(client.receive().contains("Unexpected message"));
            assertEquals(client.receive(), RawClient.CLOSED);

            client = new RawClient(light.address(""), null);
            assertTrue(client.connect());
            client.receive();
            client.send("{\"type\":\"login\",\"version\":1,\"program\":\"c1\"}");
            assertTrue(client.receive().contains("welcome"));
            for (String[] test : new String[][]{{"1", own, "error.platform.cancel", "\"type\":\"error\",\"id\":1"},
                    {"2", "ws:///_scxml/c2/1", "bad", "\"type\":\"error\",\"id\":2"},
                    {"3", own, "next", "{\"type\":\"ok\",\"id\":3}"}}) {
                client.send(String.format(event, Integer.parseInt(test[0]), test[1], test[2]));
                final String answer = client.receive();
                assertTrue(answer.contains(test[3]), answer);
            }
            client.closeBlocking();
            assert_passes(session);
        }
    }

    @Test
    public void options_are_checked() throws Exception {
        try (ServerSocket used = create_socket()) {
            for (Map<String, String> options : List.of(Map.of("ws:port", "x"), Map.of("ws:port", "65536"),
                    Map.of("ws:port", String.valueOf(used.getLocalPort())), Map.of("ws:port", "0", "ws:token", ""))) {
                try {
                    WebSocketEndpoint.start(WebSocketOptions.from_arguments(options), new FsmExecutor(false));
                    fail(options.toString());
                } catch (IOException | IllegalArgumentException e) {
                    // Expected
                }
            }
        }
        final Path path = create_path();
        for (Map<String, String> options : List.of(Map.of("ws:port", "0"), Map.of("ws:port", path.toString()), Map.of("ws:token", "t"), Map.<String, String>of())) {
            final FsmExecutor executor = new FsmExecutor(false);
            final var endpoint = WebSocketEndpoint.start(WebSocketOptions.from_arguments(options), executor);
            assertEquals(endpoint.get_address() != null, "0".equals(options.get("ws:port")));
            assertEquals(endpoint.get_location(1).startsWith("ws+unix://"), options.containsValue(path.toString()));
            executor.shutdown();
        }
    }
}
