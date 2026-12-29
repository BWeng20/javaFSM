package com.bw.fsm;

import com.bw.fsm.tracer.TraceMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the start with a run configuration.
 */
public class MainTest {

    @TempDir
    Path folder;

    private Path write(String name, String content) throws IOException {
        return Files.writeString(folder.resolve(name), content);
    }

    private RunConfiguration.Machine load_machine(String name, String content) throws IOException {
        return Main.load_run_config(write(name, content)).machines.getFirst();
    }

    @Test
    void only_the_path_of_a_machine_is_required() throws IOException {
        write("simple.scxml", """
                <scxml xmlns="http://www.w3.org/2005/07/scxml" version="1.0" datamodel="null">
                  <final id="end"/>
                </scxml>
                """);
        final Path config = write("config.json", "{\"machines\": [{\"path\": \"simple.scxml\"}]}");
        assertDoesNotThrow(() -> Main.main(new String[]{config.toString()}));
    }

    @Test
    void trace_mode_of_machine_is_optional() throws IOException {
        assertEquals(TraceMode.EVENTS, load_machine("a.json",
                "{\"machines\": [{\"path\": \"a\"}]}").get_trace_mode(TraceMode.EVENTS));
        assertEquals(TraceMode.EVENTS, load_machine("b.json",
                "{\"machines\": [{\"path\": \"a\", \"options\": {}}]}").get_trace_mode(TraceMode.EVENTS));
        assertEquals(TraceMode.ALL, load_machine("c.yaml",
                "machines:\n  - path: a\n    options:\n      trace:\n        mode: ALL\n").get_trace_mode(TraceMode.EVENTS));
    }

    @Test
    void illegal_configurations_are_reported() throws IOException {
        for (Path file : new Path[]{write("config.txt", "{}"), write("config", "{}"),
                write("no_machines.json", "{}"), write("no_path.json", "{\"machines\": [{}]}")}) {
            final String message = assertThrows(IllegalArgumentException.class,
                    () -> Main.load_run_config(file)).getMessage();
            assertTrue(message.contains(file.toString()), message);
        }
    }

    @Test
    void folder_of_a_simple_file_name_is_the_working_directory() {
        assertEquals(Path.of("").toAbsolutePath(), Main.get_folder(Path.of("config.json")));
    }
}
