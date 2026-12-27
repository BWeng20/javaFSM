package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.serializer.DefaultProtocolWriter;
import com.bw.fsm.serializer.FsmWriter;
import com.bw.fsm.tracer.TraceMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.bw.fsm.FsmTestTool.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the communication with invoked sessions and which files are used for them.
 */
class InvokeTest {

    @TempDir
    Path folder;

    @BeforeEach
    void register_datamodels() {
        get_datamodels();
    }

    private static String scxml(String content) {
        return "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' datamodel='rfsm-expression'>" + content + "</scxml>";
    }

    /**
     * The executor starts the session without an invoke id.
     */
    private static void assert_content(String content) throws IOException {
        final ScxmlSession session = new FsmExecutor(false).execute_with_data_from_xml(
                scxml(content), new ActionWrapper(), List.of(), null, "", TraceMode.NONE);
        assertEquals("pass", finish(session, 8000));
    }

    /**
     * Invokes a child and exchanges events with it.
     */
    private static String talk_to_child() {
        return "<state id='s'><onentry><send event='timeout' delay='5s'/></onentry>"
                + "<invoke id='child' type='scxml'><content>"
                + scxml("<state id='c'><onentry><send target='#_parent' event='ready'/></onentry>"
                + "<transition event='ping' target='end'/></state><final id='end'/>")
                + "</content></invoke>"
                + "<transition event='ready'><send target='#_child' event='ping'/></transition>"
                + "<transition event='done.invoke.child' target='pass'/>"
                + "<transition event='timeout' target='fail'/></state>"
                + "<final id='pass'/><final id='fail'><onentry><send target='#_parent' event='failed'/></onentry></final>";
    }

    @Test
    void started_session_can_send_events_to_its_child() throws IOException {
        assert_content(talk_to_child());
    }

    @Test
    void invoked_session_can_send_events_to_its_child() throws IOException {
        assert_content("<state id='top'><invoke id='middle' type='scxml'><content>" + scxml(talk_to_child())
                + "</content></invoke><transition event='failed' target='fail'/>"
                + "<transition event='done.invoke.middle' target='pass'/></state><final id='pass'/><final id='fail'/>");
    }

    /**
     * The child sends the event if it is cancelled, so always after the cancellation.
     */
    @Test
    void events_of_cancelled_child_are_ignored() throws IOException {
        assert_content("<state id='s'><invoke id='child' type='scxml'><content>"
                + scxml("<state id='c'><onentry><send target='#_parent' event='ready'/></onentry>"
                + "<onexit><send target='#_parent' event='late'/></onexit></state>")
                + "</content></invoke><transition event='ready' target='cancelled'/></state>"
                + "<state id='cancelled'><onentry><send event='timeout' delay='300ms'/></onentry>"
                + "<transition event='late' target='fail'/><transition event='timeout' target='pass'/></state>"
                + "<final id='pass'/><final id='fail'/>");
    }

    @Test
    void endless_loops_can_be_cancelled() throws Exception {
        for (String content : new String[]{
                "<state id='a'><transition target='b'/></state><state id='b'><transition target='a'/></state>",
                "<state id='a'><transition event='*'><send event='x'/></transition><onentry><send event='x'/></onentry></state>",
                "<state id='a'/>"}) {
            final ScxmlSession session = new FsmExecutor(false).execute_with_data_from_xml(
                    scxml(content), new ActionWrapper(), List.of(), null, "", TraceMode.NONE);
            Thread.sleep(50);
            session.cancel();
            session.thread.join(3000);
            assertFalse(session.thread.isAlive(), content);
        }
    }

    @Test
    void done_data_is_returned_to_the_invoking_session() {
        final String document = """
                <scxml datamodel='{parent}'><state id='s0'>
                  <invoke type='scxml' id='i'><content>
                    <scxml datamodel='{child}'>
                      <datamodel><data id='v' expr='1'/><data id='l' expr='[6,7]'/></datamodel>
                      <final id='f'>
                        <onentry><assign location='v' expr='2'/></onentry>
                        <donedata>{data}</donedata>
                      </final>
                    </scxml></content></invoke>
                  <transition event='done.invoke.i' cond='{condition}' target='pass'/>
                  <transition event='*' target='fail'/></state>
                <final id='pass'/><final id='fail'/></scxml>""";
        final String[][] tests = {
                {"<param name='k' expr='v'/><param name='l' location='l'/>",
                        "_event.data.k == 2 &amp;&amp; _event.data.l[1] == 7"},
                {"<content expr='l'/>", "_event.data[1] == 7"},
                {"<content>21</content>", "_event.data == 21"},
                {"<content>some text</content>", "_event.data == \"some text\""},
                // The illegal parameter is ignored
                {"<param name='k' expr='nope'/><param name='l' expr='3'/>", "_event.data.l == 3"},
        };
        for (String[] test : tests)
            for (String parent : get_datamodels())
                for (String child : get_datamodels())
                    assert_passes(document.replace("{parent}", parent).replace("{child}", child)
                            .replace("{data}", test[0]).replace("{condition}", test[1]));
    }

    /**
     * Starts the child. Ends in state "ok" if the child is the expected one.
     */
    private static String parent(String src, String expected) {
        return scxml("<state id='s'><invoke id='c' src='" + src + "'/>"
                + "<transition event='child." + expected + "' target='ok'/>"
                + "<transition event='child.*' target='wrong'/><transition event='error.*' target='failed'/></state>"
                + "<final id='ok'/><final id='wrong'/><final id='failed'/>");
    }

    private static String child(String name) {
        return scxml("<state id='e'><onentry><send target='#_parent' event='child." + name + "'/></onentry>"
                + "<transition target='f'/></state><final id='f'/>");
    }

    /**
     * Forwards the event of its own child.
     */
    private static String child_with_child(String src) {
        return scxml("<state id='s'><invoke id='c' src='" + src + "'/>"
                + "<transition event='child.*' target='f'><send target='#_parent' eventexpr='_event.name'/></transition>"
                + "<transition event='error.*' target='f'><send target='#_parent' event='child.failed'/></transition>"
                + "</state><final id='f'/>");
    }

    private void write(String name, String content) throws IOException {
        final Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    /**
     * Returns the final state.
     */
    private String run_file(String name, Path... include_paths) {
        final IncludePaths paths = new IncludePaths();
        for (Path path : include_paths)
            paths.add(path);
        final FsmExecutor executor = new FsmExecutor(false);
        executor.set_include_paths(paths);
        return finish(executor.execute(folder.resolve(name).toString(), new ActionWrapper(), TraceMode.NONE), 5000);
    }

    @Test
    void child_is_found_next_to_its_parent() throws IOException {
        write("a/main.scxml", parent("file:child.scxml", "a"));
        write("a/child.scxml", child("a"));
        write("b/main.scxml", parent("child.scxml", "b"));
        write("b/child.scxml", child("b"));
        write("c/main.scxml", parent("child.scxml", "a"));
        for (String name : new String[]{"a", "b", "c"})
            assertEquals("ok", run_file(name + "/main.scxml", folder.resolve("a")), name);
        assertEquals("failed", run_file("c/main.scxml"));
    }

    @Test
    void nested_child_is_found_next_to_its_own_parent() throws IOException {
        write("main.scxml", parent("sub/middle.scxml", "sub"));
        write("sub/middle.scxml", child_with_child("child.scxml"));
        write("sub/child.scxml", child("sub"));
        write("child.scxml", child("main"));
        assertEquals("ok", run_file("main.scxml"));
    }

    /**
     * The paths of inline FSMs start at the file that contains them.
     */
    @Test
    void inline_child_uses_the_files_of_its_parent() throws IOException {
        write("main.scxml", parent("", "inline").replace("<invoke id='c' src=''/>",
                "<invoke id='c'><content>" + child_with_child("child.scxml") + "</content></invoke>"));
        write("child.scxml", child("inline"));
        assertEquals("ok", run_file("main.scxml"));
    }

    /**
     * The same rules are used for binary files.
     */
    @Test
    void child_of_binary_file_is_found() throws IOException {
        write("main.scxml", parent("child.scxml", "x"));
        write("child.scxml", child("x"));
        final Fsm fsm = new ScxmlReader().parse_from_xml_file(folder.resolve("main.scxml"));
        try (var out = Files.newOutputStream(folder.resolve("main.rfsm"))) {
            new FsmWriter(new DefaultProtocolWriter(out)).write(fsm);
        }
        assertEquals("ok", run_file("main.rfsm"));
    }
}
