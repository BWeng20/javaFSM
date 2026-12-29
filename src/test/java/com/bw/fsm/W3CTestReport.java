package com.bw.fsm;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collects the results of the W3C tests and writes them as Markdown.<br>
 * The same results always create the same file.
 */
public class W3CTestReport {

    private static final Pattern COMMENT = Pattern.compile("<!--(.*?)-->", Pattern.DOTALL);
    private static final Pattern SPECIAL_CHARACTERS = Pattern.compile("[\\\\`*_<\\[|]");

    private record Result(boolean succeeded, String description) {
    }

    /**
     * The results by file name, for each title.
     */
    private final Map<String, Map<String, Result>> sections = new TreeMap<>();

    /**
     * Adds the result of a test, can be called by several threads.
     *
     * @param section The title of the table, e.g. "Mandatory Tests". The tables are sorted by title.
     */
    public synchronized void add(String section, Path scxml_file, boolean succeeded) {
        final String name = scxml_file.getFileName().toString();
        sections.computeIfAbsent(section, s -> new TreeMap<>())
                .put(name, new Result(succeeded, read_description(scxml_file)));
    }

    public synchronized void write(Path file) throws IOException {
        Files.writeString(file, this.toString());
    }

    /**
     * Returns the report.
     */
    @Override
    public synchronized String toString() {
        final StringBuilder sb = new StringBuilder(50000);
        sb.append("# Results of the W3C Tests\n\n")
                .append("Written by [W3CTest](src/test/java/com/bw/fsm/W3CTest.java), see [Tests from W3C](W3C_TESTS_README.md).\n")
                .append("The descriptions are the ones of the W3C.\n");
        for (var section : sections.entrySet()) {
            final var results = section.getValue();
            final long succeeded = results.values().stream().filter(Result::succeeded).count();
            sb.append("\n## ").append(section.getKey()).append("\n\n")
                    .append("__Result__: ").append(succeeded).append(" of ").append(results.size()).append(" tests succeeded\n\n")
                    .append("| Test | Result | Description |\n")
                    .append("|------|--------|-------------|\n");
            results.forEach((name, result) -> sb
                    .append("| ").append(name)
                    .append(" | ").append(result.succeeded() ? "OK" : "__Failed__")
                    .append(" | ").append(escape(result.description())).append(" |\n"));
        }
        return sb.toString();
    }

    /**
     * The first comment of the file is the description of the test.
     */
    private static String read_description(Path scxml_file) {
        try {
            final Matcher matcher = COMMENT.matcher(Files.readString(scxml_file, StandardCharsets.UTF_8));
            return matcher.find() ? matcher.group(1).strip().replaceAll("\\s+", " ") : "";
        } catch (IOException e) {
            Log.warn("Can't read the description of '%s': %s", scxml_file, e.getMessage());
            return "";
        }
    }

    /**
     * Escapes all characters that have a meaning in a table of Markdown.
     */
    static String escape(String text) {
        return SPECIAL_CHARACTERS.matcher(text).replaceAll("\\\\$0");
    }
}
