package com.bw.fsm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class W3CTestReportTest {

    @TempDir
    Path folder;

    private Path create(String name, String text) throws IOException {
        return Files.writeString(folder.resolve(name), text);
    }

    @Test
    void containsAllResults() throws IOException {
        final W3CTestReport report = new W3CTestReport();
        report.add("Optional Tests", create("test3.scxml", "<scxml/>"), true);
        report.add("Mandatory Tests", create("test2.scxml", "<!-- second --><scxml><!-- other --></scxml>"), false);
        report.add("Mandatory Tests", create("test1.scxml", "<!-- first\r\n   test --><scxml/>"), true);

        final Path file = folder.resolve("report.md");
        report.write(file);

        final String text = Files.readString(file);
        assertTrue(text.contains("""

                ## Mandatory Tests

                __Result__: 1 of 2 tests succeeded

                | Test | Result | Description |
                |------|--------|-------------|
                | test1.scxml | OK | first test |
                | test2.scxml | __Failed__ | second |

                ## Optional Tests

                __Result__: 1 of 1 tests succeeded

                | Test | Result | Description |
                |------|--------|-------------|
                | test3.scxml | OK |  |
                """), text);
    }

    @Test
    void escapesMarkdown() {
        assertEquals("\\<send> sets \\_event.data to a\\|b \\*", W3CTestReport.escape("<send> sets _event.data to a|b *"));
    }
}
