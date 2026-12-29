package com.bw.fsm.serializer;

import com.bw.fsm.Fsm;
import com.bw.fsm.IncludePaths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ScxmlToFsmTest {

    private static final String DOCUMENT = """
            <scxml xmlns="http://www.w3.org/2005/07/scxml" xmlns:xi="http://www.w3.org/2001/XInclude" version="1.0">
              <state id="a"><transition event="go" target="b"/></state>
              CONTENT
            </scxml>""";

    @TempDir
    Path folder;

    private Path source;
    private Path target;

    @BeforeEach
    void set_paths() {
        source = folder.resolve("a.scxml");
        target = folder.resolve("a.rfsm");
    }

    @Test
    void converts_a_file() throws IOException {
        Files.writeString(source, DOCUMENT.replace("CONTENT", "<final id='b'/>"));
        assertEquals(0, ScxmlToFsm.run(new String[]{source.toString(), target.toString()}));
        final Fsm fsm = FsmReader.read_from_file(target);
        assertSame(fsm.statesNames.get("b"), fsm.statesNames.get("a").transitions.head().target.getFirst());
    }

    /**
     * The path of the file must not be part of the result.
     */
    @Test
    void name_does_not_contain_the_folder() throws IOException {
        final String document = DOCUMENT.replace("CONTENT", "<final id='b'/>");
        source = folder.resolve("light.v2.scxml");
        Files.writeString(source, document);
        ScxmlToFsm.convert(source.toString(), target, new IncludePaths());
        assertEquals("light.v2", FsmReader.read_from_file(target).name);
        Files.writeString(source, document.replace("version=", "name='Own' version="));
        ScxmlToFsm.convert(source.toString(), target, new IncludePaths());
        assertEquals("Own", FsmReader.read_from_file(target).name);
        assertEquals("a", ScxmlToFsm.get_fsm_name("https://example.com/b/a.scxml?v=1.2/3"));
    }

    @Test
    void include_paths_are_used() throws IOException {
        final Path includes = Files.createDirectory(folder.resolve("includes"));
        Files.writeString(includes.resolve("b.xml"), "<final xmlns='http://www.w3.org/2005/07/scxml' id='b'/>");
        Files.writeString(source, DOCUMENT.replace("CONTENT", "<xi:include href='b.xml' parse='text'/>"));
        assertEquals(2, ScxmlToFsm.run(new String[]{source.toString(), target.toString()}));
        assertFalse(Files.exists(target));
        assertEquals(0, ScxmlToFsm.run(new String[]{"-includePaths", includes.toString(), source.toString(), target.toString()}));
        assertTrue(FsmReader.read_from_file(target).statesNames.get("b").is_final);
    }

    @Test
    void failures_keep_existing_files() throws IOException {
        // Unknown state "b"
        final String wrong = DOCUMENT.replace("CONTENT", "");
        Files.writeString(source, wrong);
        Files.writeString(target, "old");
        assertEquals(2, ScxmlToFsm.run(new String[]{source.toString(), target.toString()}));
        assertEquals("old", Files.readString(target));

        final String correct = DOCUMENT.replace("CONTENT", "<final id='b'/>");
        Files.writeString(source, correct);
        assertEquals(2, ScxmlToFsm.run(new String[]{source.toString(), source.toString()}));
        assertEquals(correct, Files.readString(source));
    }

    @Test
    void wrong_arguments_are_reported() {
        for (String[] args : new String[][]{{}, {"a.scxml"}, {"a", "b", "c"}, {"-unknown", "a", "b"}, {"a", "b", "-includePaths"}})
            assertEquals(1, ScxmlToFsm.run(args), String.join(" ", args));
        assertEquals(0, ScxmlToFsm.run(new String[]{"-help"}));
    }
}
