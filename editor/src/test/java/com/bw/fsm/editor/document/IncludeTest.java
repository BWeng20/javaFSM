package com.bw.fsm.editor.document;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.fsm.Fsm;
import com.bw.fsm.IncludePaths;
import com.bw.fsm.ScxmlReader;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public class IncludeTest {

    private static final String TEXT = """
            <scxml xmlns:xi="http://www.w3.org/2001/XInclude" version="1.0">
                <state id="a">
                    <onentry/>
                    <transition event="e" target="i1"/>
                    <xi:include href="sub/transitions.xml" parse="text"/>
                </state>
                <xi:include href="sub/states.xml" parse="text"/>
                <state id="b"/>
            </scxml>
            """;

    private Path folder;
    private Path file;
    private ScxmlDocument document;

    @BeforeMethod
    public void createFiles() throws IOException, DocumentException {
        folder = Files.createTempDirectory("include");
        file = folder.resolve("main.scxml");
        Files.createDirectory(folder.resolve("sub"));
        Files.writeString(folder.resolve("sub/states.xml"), """
                <?xml version="1.0" encoding="UTF-8"?>
                <state id="i1"><transition event="x" target="b"/><include href="inner.xml" parse="text"/></state>
                <state id="i2"/>
                """);
        Files.writeString(folder.resolve("sub/inner.xml"), "<state id='i1a'/>");
        Files.writeString(folder.resolve("sub/transitions.xml"), "<transition event='y' target='i2'/>");
        Files.writeString(file, TEXT);
        document = new ScxmlDocument(TEXT, file);
    }

    @AfterMethod
    public void deleteFiles() throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Test
    public void includedElementsAreFound() throws IOException {
        assertEquals(document.getRoot().getChildren().stream().map(StateNode::getId).toList(), List.of("a", "i1", "i2", "b"));
        assertEquals(document.getState("i1a").getParent(), document.getState("i1"));
        assertEquals(document.getState("i1a").getIncludedFile(), "sub/states.xml");
        assertNull(document.getState("a").getIncludedFile());
        assertEquals(document.getState("a").getTransitions().size(), 2);
        assertTrue(document.getState("a").getTransitions().get(1).isIncluded());
        assertTrue(document.isComplete());
        assertEquals(ScxmlChecker.check(document), List.of());

        // The runtime finds the same
        Fsm fsm = new ScxmlReader().parse_from_xml_file(file);
        for (String id : document.getStateIds()) {
            assertTrue(fsm.statesNames.containsKey(id), id);
        }
    }

    @Test
    public void realFilesAreKnown() {
        assertEquals(document.getState("i1").getIncludedPath(), folder.resolve("sub/states.xml").toAbsolutePath().normalize());
        assertEquals(document.getState("i1a").getIncludedPath(), folder.resolve("sub/inner.xml").toAbsolutePath().normalize());
        assertEquals(document.getState("a").getTransitions().get(1).getIncludedPath(),
                folder.resolve("sub/transitions.xml").toAbsolutePath().normalize());
        assertNull(document.getState("a").getIncludedPath());
        assertNull(document.getState("a").getTransitions().getFirst().getIncludedPath());
    }

    @Test
    public void includePathsAreSearched() throws IOException, DocumentException {
        Files.createDirectories(folder.resolve("lib1/x"));
        Files.createDirectory(folder.resolve("lib2"));
        // The first one is used
        Files.writeString(folder.resolve("lib1/x/part.xml"), "<state id='p1'><include href='/more.xml' parse='text'/></state>");
        Files.createDirectory(folder.resolve("lib2/x"));
        Files.writeString(folder.resolve("lib2/x/part.xml"), "<state id='wrong'/>");
        Files.writeString(folder.resolve("lib2/more.xml"), "<state id='p2'/>");
        String text = "<scxml><state id='a'/><include href='x/part.xml' parse='text'/></scxml>";
        List<Path> paths = List.of(folder.resolve("lib1"), folder.resolve("lib2"));

        document = ScxmlDocument.open(text, file, List.of());
        assertFalse(document.isComplete());
        document.setIncludePaths(paths);
        assertTrue(document.isComplete());
        assertEquals(document.getStateIds(), Set.of("a", "p1", "p2"));
        assertEquals(ScxmlDocument.open(text, file, paths).getStateIds(), document.getStateIds());

        // Same order as in the runtime
        Files.writeString(file, text);
        ScxmlReader reader = new ScxmlReader().withIncludePaths(new IncludePaths(paths));
        for (int i = 0; i < 2; ++i) {
            Fsm fsm = reader.parse_from_xml_file(file);
            for (String id : document.getStateIds()) {
                assertTrue(fsm.statesNames.containsKey(id), id);
            }
            // Files beside the document are preferred
            Files.createDirectories(folder.resolve("x"));
            Files.writeString(folder.resolve("x/part.xml"), "<state id='beside'/>");
            document.setIncludePaths(paths);
            assertEquals(document.getStateIds(), Set.of("a", "beside"));
        }

        // Also possible before the document is stored
        document = new ScxmlDocument("<scxml><include href='more.xml' parse='text'/></scxml>");
        assertFalse(document.isComplete());
        document.setIncludePaths(paths);
        assertEquals(document.getStateIds(), Set.of("p2"));
    }

    @Test
    public void includedElementsAreNotChanged() {
        StateNode i1 = document.getState("i1");
        TransitionNode transition = i1.getTransitions().getFirst();
        TransitionData data = new TransitionData(false, List.of("z"), null, List.of("a"));
        expectThrows(DocumentException.class, () -> document.renameState(i1, "new", null));
        expectThrows(DocumentException.class, () -> document.removeState(i1));
        expectThrows(DocumentException.class, () -> document.removeStates(List.of(document.getState("b"), i1)));
        expectThrows(DocumentException.class, () -> document.changeType(i1, StateType.PARALLEL));
        expectThrows(DocumentException.class, () -> document.addState(i1, "n", StateType.STATE, null, DiagramLayout.EMPTY));
        expectThrows(DocumentException.class, () -> document.addTransition(i1, data));
        expectThrows(DocumentException.class, () -> document.changeTransition(transition, data));
        expectThrows(DocumentException.class, () -> document.removeTransition(transition));
        expectThrows(DocumentException.class, () -> document.setContent(i1, "<onentry/>"));
        expectThrows(DocumentException.class, () -> document.setSourcePosition(transition, new Point2D.Float()));
        expectThrows(DocumentException.class, () -> document.copy(List.of(i1), Map.of()));
        expectThrows(DocumentException.class, () -> document.paste(i1, TEXT, null, DiagramLayout.EMPTY));
        assertEquals(document.getText(), TEXT);
        assertFalse(document.canUndo());
    }

    @Test
    public void ownElementsAreChanged() throws DocumentException {
        PosAndBounds position = new PosAndBounds(new Point2D.Float(1, 2), new Rectangle2D.Float(1, 2, 50, 80));
        document.setPositions(new DiagramLayout(Map.of(document.getState("i1"), position, document.getState("b"), position),
                Map.of(), Map.of()));
        assertNull(document.getState("i1").getPosition());
        assertEquals(document.getState("b").getPosition(), position);
        document.undo();

        // Included files that refer to it are not changed
        document.renameState(document.getState("b"), "c", null);
        assertEquals(ScxmlChecker.check(document).stream().map(Problem::toString).toList(),
                List.of("i1: Unknown target \"b\"", "c: The state can't be reached"));
        document.undo();

        // An included state can be the initial one
        document.setInitial(document.getState("i2"));
        assertEquals(document.getRoot().getInitialIds(), List.of("i2"));
        document.undo();

        document.addTransition(document.getState("a"), new TransitionData(false, List.of("n"), null, List.of("i2")));
        assertTrue(document.getText().contains("""
                        <xi:include href="sub/transitions.xml" parse="text"/>
                        <transition event="n" target="i2"/>
                """), document.getText());
        document.undo();
        assertEquals(document.getText(), TEXT);
    }

    @Test
    public void includesKeepTheirPlace() throws DocumentException {
        assertEquals(document.getContent(document.getState("a")), "<onentry/>");
        assertEquals(document.getContent(document.getRoot()), "");
        document.setContent(document.getState("b"), "<xi:include href=\"sub/inner.xml\" parse=\"text\"/>");
        assertTrue(document.getState("b").getChildren().getFirst().isIncluded());
        // Only the outer state is removed, not the included one
        document.removeState(document.getState("b"));
        assertEquals(document.getText(), TEXT.replace("<state id=\"b\"/>",
                "<xi:include href=\"sub/inner.xml\" parse=\"text\"/>"));
    }

    @Test
    public void wrongIncludesAreReported() throws IOException, DocumentException {
        Files.writeString(folder.resolve("sub/broken.xml"), "<state>");
        Files.writeString(folder.resolve("sub/loop.xml"), "<state id='l'><include href='loop.xml' parse='text'/></state>");
        for (String include : List.of("href='missing.xml' parse='text'", "href='sub/states.xml'", "parse='text'",
                "href='sub/broken.xml' parse='text'", "href='sub/loop.xml' parse='text'",
                "href='main.scxml' parse='text'", "href='sub/states.xml' parse='text' xpointer='x'")) {
            ScxmlDocument wrong = new ScxmlDocument("<scxml><state id='a'><transition target='u'/><include " + include
                    + "/></state></scxml>", file);
            assertFalse(wrong.isComplete(), include);
            assertEquals(ScxmlChecker.check(wrong).size(), 1, include);
        }
    }

    @Test
    public void includesAreReadAfterStoring() throws DocumentException {
        document = new ScxmlDocument(TEXT);
        assertFalse(document.isComplete());
        assertNull(document.getState("i1"));
        document.setFile(file);
        assertTrue(document.isComplete());
        assertEquals(document.getState("i1").getParent(), document.getRoot());
        document.setFile(null);
        assertFalse(document.isComplete());
    }
}
