package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.eventIoProcessor.RemoteServer;
import com.bw.fsm.tracer.TraceMode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests what uploaded FSMs can access.
 */
class AccessLimitsTest {

    @TempDir
    Path folder;
    private Path allowed;
    private Path secret;
    private final FsmExecutor executor = new FsmExecutor(false);

    @BeforeEach
    void create_files() throws IOException {
        FsmTestTool.get_datamodels();
        allowed = Files.createDirectories(folder.resolve("allowed"));
        // The name starts with the one of the allowed folder.
        secret = Files.writeString(Files.createDirectories(folder.resolve("allowed2")).resolve("secret.txt"), "1");
        Files.writeString(allowed.resolve("lib.txt"), "1");
    }

    private static String scxml(String content) {
        return "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' datamodel='rfsm-expression'>" + content + "</scxml>";
    }

    private static String data(Object src) {
        return scxml("<datamodel><data id='d' src='" + src + "'/></datamodel><state id='s'/>");
    }

    private FsmServer server(AccessLimits limits) {
        return new FsmServer(executor, new ActionWrapper(), TraceMode.NONE, limits);
    }

    private static AccessLimits folders(Path... folders) {
        return new AccessLimits(List.of(folders), List.of(), List.of());
    }

    private static AccessLimits web(String... addresses) {
        return new AccessLimits(List.of(), List.of(addresses), List.of());
    }

    private void assert_accepted(AccessLimits limits, String xml) {
        assertDoesNotThrow(() -> server(limits).upload("p", new FsmPackage("main.scxml", Map.of("main.scxml", xml,
                "own.txt", "1"))), xml);
    }

    private String assert_rejected(AccessLimits limits, String xml) {
        return String.join("\n", assertThrows(RequestException.class, () -> server(limits).upload("p",
                new FsmPackage("main.scxml", Map.of("main.scxml", xml))), xml).get_errors());
    }

    @Test
    void files_of_uploaded_fsms_are_limited() {
        assert_accepted(AccessLimits.STRICT, data("own.txt"));
        for (Object src : new Object[]{secret, secret.toUri(), "/" + secret, allowed.resolve("lib.txt"),
                // Exists in the working directory or in its parent.
                Files.exists(Path.of("build.gradle")) ? "build.gradle" : "../build.gradle"}) {
            assertTrue(assert_rejected(AccessLimits.STRICT, data(src)).contains("-access:folders"));
            assert_accepted(AccessLimits.UNLIMITED, data(src));
        }
        // The message doesn't tell which files exist.
        final Path missing = secret.resolveSibling("missing.txt");
        assertEquals(assert_rejected(AccessLimits.STRICT, data(secret)).replace("secret", "missing"),
                assert_rejected(AccessLimits.STRICT, data(missing)));

        assert_accepted(folders(allowed), data(allowed.resolve("lib.txt")));
        assert_accepted(folders(allowed), data(allowed.resolve("../allowed/lib.txt")));
        assert_rejected(folders(allowed), data(secret));
        assert_rejected(folders(allowed), data(allowed.resolve("../allowed2/secret.txt")));
    }

    @Test
    void include_paths_are_allowed() {
        executor.set_include_paths(new IncludePaths(List.of(allowed)));
        assert_accepted(AccessLimits.STRICT, data("lib.txt"));
        assert_rejected(AccessLimits.STRICT, data("../allowed2/secret.txt"));
    }

    @Test
    void links_are_resolved() throws Exception {
        final Path link = allowed.resolve("link");
        if (java.io.File.separatorChar == '\\') {
            // Normal links need special rights on Windows.
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), secret.getParent().toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());
        } else {
            Files.createSymbolicLink(link, secret.getParent());
        }
        try {
            final Path file = link.resolve(secret.getFileName());
            assert_accepted(AccessLimits.UNLIMITED, data(file));
            assert_rejected(folders(allowed), data(file));
            assert_accepted(folders(allowed, secret.getParent()), data(file));
        } finally {
            Files.delete(link);
        }
    }

    @Test
    void invoked_fsms_have_the_same_limits() throws Exception {
        final Path child = Files.writeString(allowed.resolve("child.scxml"), data(secret));
        // The path is only known at runtime.
        final String main = scxml("<datamodel><data id='p' expr=\"'" + child.toUri() + "'\"/></datamodel>"
                + "<state id='s'><invoke srcexpr='p'/><transition event='error' target='failed'/>"
                + "<transition event='timeout' target='started'/><onentry><send event='timeout' delay='500ms'/></onentry></state>"
                + "<final id='failed'/><final id='started'/>");
        for (var test : Map.of(folders(allowed), "failed", AccessLimits.UNLIMITED, "started").entrySet()) {
            final FsmServer server = server(test.getKey());
            server.upload("p", new FsmPackage("main.scxml", Map.of("main.scxml", main)));
            final ScxmlSession session = executor.state.sessions.get(server.start("p", null, List.of()).session());
            assertNotNull(session);
            session.thread.join(10_000);
            assertEquals(List.of(test.getValue()), session.global_data.final_configuration);
        }
    }

    /**
     * Files that were specified by the user of the program can use everything.
     */
    @Test
    void documents_are_not_limited() throws Exception {
        final String document = Files.writeString(folder.resolve("main.scxml"), data(secret)).toString();
        final FsmServer server = server(AccessLimits.STRICT);
        server.add_document(document);
        server.stop(server.start(document, null, List.of()).run());
    }

    @Test
    void web_addresses_of_uploaded_fsms_are_limited() throws IOException {
        final List<String> requests = new CopyOnWriteArrayList<>();
        final HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 0), 0);
        final String start = "http://127.0.0.1:" + http.getAddress().getPort();
        http.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            requests.add(path);
            final String target = switch (path) {
                case "/a/to_a" -> "x.txt";
                case "/a/to_b" -> start + "/b/x.txt";
                case "/a/to_file" -> secret.toUri().toString();
                case "/a/loop" -> "/a/loop";
                default -> null;
            };
            if (target != null)
                exchange.getResponseHeaders().add("Location", target);
            final byte[] content = "1".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(target == null ? 200 : 302, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        http.start();
        try {
            assertTrue(assert_rejected(AccessLimits.STRICT, data(start + "/a/x.txt")).contains("-access:web"));
            assertEquals(List.of(), requests);
            assert_accepted(AccessLimits.UNLIMITED, data(start + "/a/x.txt"));

            for (AccessLimits limits : new AccessLimits[]{web(start + "/a/"), web(start + "/a")}) {
                assert_accepted(limits, data(start + "/a/x.txt"));
                assert_accepted(limits, data(start + "/a/to_a"));
                requests.clear();
                for (String path : new String[]{"/b/x.txt", "/ab/x.txt", "/a/../b/x.txt", "/a/%2e%2e/b/x.txt"})
                    assert_rejected(limits, data(start + path));
                for (String address : new String[]{start.replace("http:", "https:") + "/a/x.txt", "http://127.0.0.1:1/a/x.txt",
                        start.replace("127.0.0.1", "u@127.0.0.1") + "/a/x.txt", "ftp://127.0.0.1/a/x.txt",
                        "jar:" + secret.toUri() + "!/x"})
                    assert_rejected(limits, data(address));
                assertEquals(List.of(), requests);
                assert_rejected(limits, data(start + "/a/to_b"));
                assert_rejected(limits, data(start + "/a/to_file"));
                assertEquals(List.of("/a/to_b", "/a/to_file"), requests);
                assertTrue(assert_rejected(limits, data(start + "/a/loop")).contains("too many"));
            }
            assert_accepted(web(start), data(start + "/a/to_b"));
        } finally {
            http.stop(0);
        }
    }

    @Test
    void illegal_addresses_are_reported() {
        for (String address : new String[]{"", "x.txt", ":x", "http://127.0.0.1/a|b", "unknown:x"})
            assertThrows(IOException.class, () -> AccessLimits.UNLIMITED.open(address), address);
    }

    @Test
    void external_entities_are_never_loaded() throws IOException {
        final String document = "<!DOCTYPE scxml [%s]>" + scxml("<datamodel><data id='d'>%s</data></datamodel><state id='s'/>");
        final Path dtd = Files.writeString(folder.resolve("x.dtd"), "<!ENTITY e '1'>");
        final String external = String.format(document, "<!ENTITY e SYSTEM '" + secret.toUri() + "'>", "&e;");
        final String message = assertThrows(IOException.class, () -> new ScxmlReader().parse_from_xml(external)).getMessage();
        assertTrue(message.contains("external entity 'e'"), message);
        assertThrows(IOException.class, () -> new ScxmlReader().parse_from_xml(
                String.format(document, "<!ENTITY % p SYSTEM '" + dtd.toUri() + "'> %p;", "&e;")));
        // Still possible
        new ScxmlReader().parse_from_xml(String.format(document, "<!ENTITY e '1'>", "&e;"));
        new ScxmlReader().parse_from_xml("<!DOCTYPE scxml SYSTEM 'http://127.0.0.1:1/scxml.dtd'>" + scxml("<state id='s'/>"));
    }

    @Test
    void event_targets_are_limited() throws IOException {
        for (String name : new String[]{"localhost:80", "127.0.0.1:5600", "[::1]:5600"})
            AccessLimits.STRICT.check_event_target(RemoteServer.tcp(name));
        AccessLimits.STRICT.check_event_target(RemoteServer.unix(folder.resolve("x.sock")));
        for (String name : new String[]{"example.com:80", "10.0.0.1:80", "127.0.0.1.example.com:80", "localhost.example.com:80"})
            assertThrows(IOException.class, () -> AccessLimits.STRICT.check_event_target(RemoteServer.tcp(name)), name);
        // Would contact another computer.
        if (java.io.File.separatorChar == '\\')
            assertThrows(IOException.class,
                    () -> AccessLimits.STRICT.check_event_target(new RemoteServer(true, "//host/share/x.sock")));

        final AccessLimits limits = new AccessLimits(null, null, List.of("ws://Example.com:5600/"));
        limits.check_event_target(RemoteServer.tcp("example.com:5600"));
        assertThrows(IOException.class, () -> limits.check_event_target(RemoteServer.tcp("example.com:80")));
    }

    @Test
    void limits_are_read_from_arguments() throws IOException {
        final AccessLimits strict = AccessLimits.from_arguments(Map.of());
        assert_rejected(strict, data(secret));
        assertThrows(IOException.class, () -> strict.check_event_target(RemoteServer.tcp("h:1")));

        final AccessLimits limits = AccessLimits.from_arguments(Map.of(
                "access:folders", String.join(java.io.File.pathSeparator, folder.resolve("missing").toString(), allowed.toString()),
                "access:web", "http://a, https://b/x", "access:events", "ws://a:1,ws://b:2"));
        assert_accepted(limits, data(allowed.resolve("lib.txt")));
        assert_rejected(limits, data(secret));
        limits.check_event_target(RemoteServer.tcp("b:2"));

        final AccessLimits all = AccessLimits.from_arguments(Map.of(
                "access:folders", "all", "access:web", "all", "access:events", "all"));
        assert_accepted(all, data(secret));
        all.check_event_target(RemoteServer.tcp("h:1"));

        for (Map<String, String> illegal : List.of(Map.of("access:web", "example.com"), Map.of("access:web", "file:///x"),
                Map.of("access:events", "http://h"), Map.of("access:events", "ws+unix:///x.sock")))
            assertThrows(IllegalArgumentException.class, () -> AccessLimits.from_arguments(illegal), illegal.toString());
    }
}
