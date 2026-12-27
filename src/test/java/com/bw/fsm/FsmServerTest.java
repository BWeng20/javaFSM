package com.bw.fsm;

import com.bw.fsm.FsmServer.RunInfo;
import com.bw.fsm.FsmServer.RunPhase;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.tracer.TraceMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests packages and runs.
 */
class FsmServerTest {

    /**
     * Collects the arguments of the action "report".
     */
    private final List<String> reports = new CopyOnWriteArrayList<>();
    private final FsmExecutor executor = new FsmExecutor(false);
    private FsmServer server;

    @BeforeEach
    void create_server() {
        FsmTestTool.get_datamodels();
        final ActionWrapper actions = new ActionWrapper();
        actions.add_action("report", (arguments, global) -> {
            reports.add(arguments.get(0).toString());
            return Data.Null.NULL;
        });
        actions.add_action("abort", (arguments, global) -> {
            throw new InternalError("Expected by the test");
        });
        server = new FsmServer(executor, actions, TraceMode.NONE);
    }

    private static void wait_until(String what, BooleanSupplier condition) {
        final long start = System.nanoTime();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() - start < 10_000_000_000L, what);
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private void wait_for(String report) {
        wait_until(report, () -> reports.contains(report));
    }

    private static String scxml(String content) {
        return "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' datamodel='rfsm-expression'>" + content + "</scxml>";
    }

    private int upload(String name, Map<String, String> files) throws RequestException {
        return server.upload(name, new FsmPackage("main.scxml", files));
    }

    private String get_errors(Map<String, String> files) {
        return String.join("\n", assertThrows(RequestException.class, () -> upload("p", files)).get_errors());
    }

    private static String invoke(String src) {
        return scxml("<state id='s'><invoke src='" + src + "'/></state>");
    }

    /**
     * Reports the name on entry and "[name] left" at the end.
     */
    private static String waiting(String name) {
        return scxml("<state id='s'><onentry><script>report('" + name + "')</script></onentry>"
                + "<onexit><script>report('" + name + " left')</script></onexit></state>");
    }

    private RunPhase phase(RunInfo run) {
        return server.get_runs().stream().filter(r -> r.run() == run.run()).findFirst().orElseThrow().phase();
    }

    private void wait_for_end(RunInfo run) {
        wait_until("end of the run", () -> phase(run) == RunPhase.ended);
    }

    @Test
    void package_is_checked() throws RequestException {
        assertTrue(get_errors(Map.of("main.scxml", "<scxml")).startsWith("main.scxml: "));
        final String missing = get_errors(Map.of("main.scxml", invoke("missing.scxml")));
        assertTrue(missing.contains("State 's'") && missing.contains("missing.scxml"), missing);
        // Files can invoke each other.
        final String nested = get_errors(Map.of(
                "main.scxml", scxml("<state id='a'><invoke src='a.scxml'/><invoke src='b.scxml'/></state>"),
                "a.scxml", invoke("main.scxml"),
                "b.scxml", scxml("<state id='x'><transition target='unknown'/></state>")));
        assertTrue(nested.startsWith("b.scxml: ") && nested.contains("unknown"), nested);
        assertTrue(get_errors(Map.of("main.scxml", invoke("c.rfsm"), "c.rfsm", "x")).contains("binary"));
        assertTrue(server.get_packages().isEmpty());
        assertThrows(RequestException.class, () -> server.start("p", null, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new FsmPackage("main.scxml", Map.of()));

        // The web is not checked.
        assertEquals(1, upload("p", Map.of("main.scxml", invoke("http://127.0.0.1:1/child.scxml"))));
    }

    @Test
    void run_keeps_its_version() throws RequestException {
        final String main = scxml("<datamodel><data id='go' expr='0'/></datamodel>"
                + "<state id='s'><transition cond='go==1' target='child'/>"
                + "<transition event='later' target='child'/><onentry><send event='later' delay='300ms'/></onentry></state>"
                + "<state id='child'><invoke src='child.scxml'/></state>");
        assertEquals(1, upload("p", Map.of("main.scxml", main, "child.scxml", waiting("one"))));
        final RunInfo first = server.start("p", null, List.of());
        assertEquals(2, upload("p", Map.of("main.scxml", main, "child.scxml", waiting("two"))));
        assertEquals(List.of(new FsmServer.PackageInfo("p", 2)), server.get_packages());

        // Starts the child of the old version, although there is a new one.
        wait_for("one");
        assertFalse(reports.contains("two"));
        final RunInfo second = server.start("p", null, List.of(new ParamPair("go", new Data.Integer(1))));
        wait_for("two");
        assertEquals(1, first.version());
        assertEquals(2, second.version());

        server.stop(first.run());
        wait_for("one left");
        wait_for_end(first);
        assertEquals(RunPhase.running, phase(second));
        assertFalse(reports.contains("two left"));
        assertThrows(RequestException.class, () -> server.stop(first.run()));
    }

    @Test
    void restart_waits_for_the_old_run() throws RequestException {
        upload("p", Map.of("main.scxml", waiting("one")));
        final RunInfo first = server.start("p", null, List.of());
        wait_for("one");
        upload("p", Map.of("main.scxml", waiting("two")));
        // The old run continues if there is some error.
        assertThrows(RequestException.class, () -> server.restart(first.run(), 3, List.of()));
        assertEquals(RunPhase.running, phase(first));

        final RunInfo second = server.restart(first.run(), null, List.of());
        assertEquals(2, second.version());
        wait_for("two");
        assertEquals(List.of("one", "one left", "two"), reports);
        // Somebody else has restarted it before.
        assertThrows(RequestException.class, () -> server.restart(first.run(), null, List.of()));
        // Back to the first version.
        assertEquals(1, server.restart(second.run(), 1, List.of()).version());
    }

    @Test
    void same_package_can_run_with_different_names() throws RequestException {
        upload("p", Map.of("main.scxml", waiting("one")));
        final RunInfo bernd = server.start("bernd", "p", null, List.of());
        final RunInfo anna = server.start("anna", "p", null, List.of());
        assertEquals("bernd", bernd.name());
        assertNull(server.start("p", null, List.of()).name());
        // Also the default names are considered.
        for (String name : List.of("bernd", "p", "", "a b", "a/b"))
            assertThrows(RequestException.class, () -> server.start(name, "p", null, List.of()), name);

        // A restart keeps the name.
        assertEquals("bernd", server.restart(bernd.run(), null, List.of()).name());
        assertThrows(RequestException.class, () -> server.start("bernd", "p", null, List.of()));
        // The name of a stopped run can be used again.
        server.stop(anna.run());
        assertEquals("anna", server.start("anna", "p", null, List.of()).name());
    }

    @Test
    void names_are_split_from_files() {
        for (String[] c : new String[][]{
                {"bernd=light.scxml", "bernd", "light.scxml"},
                {"Gr\u00f6\u00dfe_1.b-c=a=b.scxml", "Gr\u00f6\u00dfe_1.b-c", "a=b.scxml"},
                {"light.scxml", null, "light.scxml"},
                {"=light.scxml", null, "=light.scxml"},
                {"bernd=", null, "bernd="},
                {"C:\\a=b.scxml", null, "C:\\a=b.scxml"},
                {"sub/a=b.scxml", null, "sub/a=b.scxml"},
                {"http://h/x.scxml?a=b", null, "http://h/x.scxml?a=b"}}) {
            final Map.Entry<String, String> result = FsmServer.split_name(c[0]);
            assertEquals(c[1], result.getKey());
            assertEquals(c[2], result.getValue());
        }
        for (String[] c : new String[][]{{"a/b\\light.v2.rfsm", "light.v2"},
                {"https://host/x/light.scxml?a=b.c", "light"}, {"light", "light"}, {".scxml", ".scxml"}})
            assertEquals(c[1], FsmServer.get_name_of_file(c[0]));
    }

    @Test
    void endless_loop_can_be_stopped() throws RequestException {
        upload("p", Map.of("main.scxml", invoke("child.scxml"), "child.scxml",
                scxml("<state id='a'><onentry><script>report('loop')</script></onentry><transition target='b'/></state>"
                        + "<state id='b'><transition target='a'/></state>")));
        final RunInfo run = server.start("p", null, List.of());
        wait_for("loop");
        server.stop(run.run());
        wait_for_end(run);
    }

    /**
     * The child has no parent anymore if its parent was aborted.
     */
    @Test
    void aborted_run_can_be_stopped() throws RequestException {
        upload("p", Map.of("child.scxml", waiting("child"), "main.scxml",
                scxml("<state id='s'><invoke src='child.scxml'/><onentry><send event='x' delay='200ms'/></onentry>"
                        + "<transition event='x'><script>abort()</script></transition></state>")));
        final RunInfo run = server.start("p", null, List.of());
        wait_for("child");
        wait_until("abort", () -> {
            synchronized (executor.state.sessions) {
                return !executor.state.sessions.containsKey(run.session());
            }
        });
        assertEquals(RunPhase.running, phase(run));
        server.stop(run.run());
        wait_for_end(run);
    }

    private static String receiver(String name) {
        return scxml("<state id='s'><onentry><script>report('" + name + "'+_sessionid)</script></onentry>"
                + "<transition event='hello'><script>report('" + name + " hello')</script></transition></state>");
    }

    /**
     * Sessions of other runs are not accessible, sessions of the same run are.
     */
    @Test
    void runs_are_separated() throws RequestException {
        upload("receiver", Map.of("main.scxml", receiver("other")));
        final RunInfo other = server.start("receiver", null, List.of());
        wait_for("other" + other.session());
        upload("sender", Map.of("child.scxml", receiver("child"), "main.scxml",
                scxml("<datamodel><data id='id' expr='0'/></datamodel><state id='s'><invoke src='child.scxml' id='c'/>"
                        + "<onentry><send event='go' delay='100ms'/></onentry>"
                        + "<transition event='go'><send event='hello' target='#_c'/>"
                        + "<send event='hello' targetexpr=\"'#_scxml_'+id\"/></transition>"
                        + "<transition event='error.communication'><script>report('rejected')</script></transition></state>")));
        server.start("sender", null, List.of(new ParamPair("id", new Data.Integer(other.session()))));
        wait_for("rejected");
        wait_for("child hello");
        assertFalse(reports.contains("other hello"));
    }

    @Test
    void shutdown_cancels_all_sessions() throws RequestException {
        upload("p", Map.of("main.scxml", invoke("child.scxml"), "child.scxml", waiting("child")));
        final RunInfo run = server.start("p", null, List.of());
        wait_for("child");
        executor.shutdown();
        wait_for_end(run);
        assertTrue(reports.contains("child left"));
    }

    @Test
    void wait_for_all_returns_after_the_last_run() throws Exception {
        upload("p", Map.of("main.scxml", scxml("<state id='s'><onentry><send event='x' delay='100ms'/></onentry>"
                + "<transition event='x' target='end'/></state><final id='end'/>")));
        final RunInfo run = server.start("p", null, List.of());
        server.wait_for_all();
        assertEquals(RunPhase.ended, phase(run));
    }
}
