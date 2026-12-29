package com.bw.fsm.ui.client;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public class PackageFilesTest {

    private Path folder;

    @BeforeMethod
    public void createFolder() throws IOException {
        folder = Files.createTempDirectory("package");
    }

    @AfterMethod
    public void deleteFolder() throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }

    private Path write(String name, String content) throws IOException {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    @Test
    public void allNeededFilesAreFound() throws IOException {
        Path main = write("app/main.scxml", """
                <?xml version="1.0"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml">
                  <datamodel><data id="d" src="data.json"/></datamodel>
                  <script src="/js/a.js"/>
                  <state id="s"><invoke src="file:../shared/child.scxml"/><invoke src="http://host/x.scxml"/></state>
                  <xi:include parse="text" href="part.xml"/>
                </scxml>""");
        write("app/data.json", "{}");
        write("app/js/a.js", "a");
        // Several root elements and no declaration.
        write("app/part.xml", "<state id='x'><onentry><script src='js/b.js'/></onentry></state><state id='y'/>");
        write("app/js/b.js", "b");
        write("app/other.js", "not needed");
        // Refers to its own folder and back to the first file.
        write("shared/child.scxml", "<scxml><script src='c.js'/><invoke src='../app/main.scxml'/></scxml>");
        write("shared/c.js", "c");
        PackageFiles files = new PackageFiles(main);
        assertEquals(files.getNotes(), List.of("main.scxml: \"http://host/x.scxml\" is loaded from the web, "
                + "the server has to allow this"));
        assertEquals(files.getMainName(), "app/main.scxml");
        assertEquals(List.copyOf(files.getContents().keySet()), List.of("app/data.json", "app/js/a.js", "app/js/b.js",
                "app/main.scxml", "app/part.xml", "shared/c.js", "shared/child.scxml"));
        assertEquals(files.getContents().get("shared/c.js"), "c");
    }

    @Test
    public void filesCanBeAdded() throws IOException {
        PackageFiles files = new PackageFiles(write("a/main.scxml", "<scxml><invoke srcexpr=\"'x' + n\"/></scxml>"));
        assertEquals(files.getMainName(), "main.scxml");
        assertEquals(files.getNotes().size(), 1);
        assertTrue(files.getNotes().getFirst().contains("'x' + n"), files.getNotes().toString());
        write("b/x.js", "x");
        files.add(write("b/x1.scxml", "<scxml><script src='x.js'/></scxml>"));
        assertEquals(files.getMainName(), "a/main.scxml");
        assertEquals(List.copyOf(files.getContents().keySet()), List.of("a/main.scxml", "b/x.js", "b/x1.scxml"));

        write("a/main.scxml", "<scxml><script src='new.js'/></scxml>");
        write("a/new.js", "new");
        write("b/x.js", "changed");
        files.reload();
        assertEquals(files.getNotes(), List.of());
        assertEquals(List.copyOf(files.getContents().keySet()),
                List.of("a/main.scxml", "a/new.js", "b/x.js", "b/x1.scxml"));
        assertEquals(files.getContents().get("b/x.js"), "changed");
    }

    @Test
    public void problemsAreNoted() throws IOException {
        Files.write(folder.resolve("binary.js"), new byte[]{(byte) 0xff, (byte) 0xfe, 0});
        PackageFiles files = new PackageFiles(write("main.scxml", """
                <scxml><script src="missing.js"/><script src="missing.js"/><script src="binary.js"/>
                <invoke src="C:/abs.scxml"/><invoke src="child.rfsm"/><invoke src="a?b*"/>
                <state></scxml>"""));
        assertEquals(List.copyOf(files.getContents().keySet()), List.of("main.scxml"));
        List<String> notes = files.getNotes();
        assertEquals(notes.size(), 6, notes.toString());
        for (int i = 0; i < notes.size(); i++) {
            String expected = List.of("missing.js", "UTF-8", "absolute", "binary FSM", "a?b*", "no valid XML").get(i);
            assertTrue(notes.get(i).contains(expected), notes.get(i));
        }
        expectThrows(IOException.class, () -> new PackageFiles(folder.resolve("none.scxml")));
    }

    @Test
    public void webAddressesAreNoted() throws IOException {
        PackageFiles files = new PackageFiles(write("main.scxml", "<scxml><script src='https://host/x.js'/></scxml>"));
        assertEquals(files.getNotes().size(), 1);
        assertTrue(files.getNotes().getFirst().contains("\"https://host/x.js\" is loaded from the web"));
    }

    @Test
    public void externalEntitiesAreNotLoaded() throws IOException {
        write("secret.txt", "<script src='secret.js'/>");
        write("secret.js", "x");
        PackageFiles files = new PackageFiles(write("main.scxml",
                "<!DOCTYPE scxml [<!ENTITY e SYSTEM \"secret.txt\">]><scxml>&e;</scxml>"));
        assertEquals(List.copyOf(files.getContents().keySet()), List.of("main.scxml"));
    }
}
