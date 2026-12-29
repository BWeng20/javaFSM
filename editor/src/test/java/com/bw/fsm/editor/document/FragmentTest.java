package com.bw.fsm.editor.document;

import com.bw.fsm.Fsm;
import com.bw.fsm.ScxmlReader;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/**
 * Edits files that are made to be included by others.
 */
public class FragmentTest {

    private static final String TEXT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!-- first -->
            <state id="a"><transition event="x" target="b"/></state>
            <!-- second -->
            <state id="b">
              <transition event="y" target="outside"/>
              <state id="b1"/>
            </state>
            """;
    private static final PosAndBounds POSITION =
            new PosAndBounds(new Point2D.Float(1, 2), new Rectangle2D.Float(1, 2, 50, 80));
    private static final String NAMESPACE = " xmlns:md=\"http://berndwengenroth.de/GraphExtension/1.0\"";

    private Path folder;
    private Path file;
    private ScxmlDocument document;

    @BeforeMethod
    public void createFile() throws IOException, DocumentException {
        folder = Files.createTempDirectory("fragment");
        file = folder.resolve("part.xml");
        document = open(TEXT);
    }

    @AfterMethod
    public void deleteFiles() throws IOException {
        Files.deleteIfExists(folder.resolve("main.scxml"));
        Files.deleteIfExists(file);
        Files.delete(folder);
    }

    private ScxmlDocument open(String text) throws DocumentException {
        return ScxmlDocument.open(text, file, List.of());
    }

    /**
     * The runtime has to accept the changed file.
     */
    private void checkRuntime(String... ids) throws IOException {
        Files.writeString(file, document.getText());
        Path main = folder.resolve("main.scxml");
        Files.writeString(main, "<scxml version='1.0' datamodel='null'><state id='outside'/>"
                + "<state id='z'><include href='part.xml' parse='text'/></state></scxml>");
        Fsm fsm = new ScxmlReader().parse_from_xml_file(main);
        for (String id : ids) {
            assertTrue(fsm.statesNames.containsKey(id), id);
        }
    }

    @Test
    public void statesAreRead() {
        assertTrue(document.isFragment());
        assertFalse(document.isModified());
        assertEquals(document.getText(), TEXT);
        assertEquals(document.getRoot().getChildren().stream().map(StateNode::getId).toList(), List.of("a", "b"));
        assertFalse(document.getState("a").isInitial());
        assertTrue(document.getState("b1").isInitial());
        assertFalse(document.getState("a").isIncluded());
        // The other states are unknown
        assertEquals(ScxmlChecker.check(document), List.of());
    }

    @Test
    public void positionsAreStored() throws Exception {
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), POSITION, document.getState("b"), POSITION,
                document.getState("b1"), POSITION), Map.of(document.getRoot(), POSITION), Map.of()));
        assertEquals(document.getText(), TEXT
                .replace("<state id=\"a\"", "<state id=\"a\"" + NAMESPACE + " md:pos=\"" + POSITION.toXml() + '"')
                .replace("<state id=\"b\"", "<state id=\"b\"" + NAMESPACE + " md:pos=\"" + POSITION.toXml() + '"')
                .replace("<state id=\"b1\"", "<state id=\"b1\" md:pos=\"" + POSITION.toXml() + '"'));
        assertEquals(document.getState("b1").getPosition(), POSITION);
        checkRuntime("a", "b", "b1");

        document.setSourcePosition(document.getState("a").getTransitions().getFirst(), new Point2D.Float(3, 4));
        assertEquals(document.getState("a").getTransitions().getFirst().getSourcePosition(), new Point2D.Float(3, 4));
        document.removeLayout(document.getRoot());
        assertNull(document.getState("a").getPosition());
        document.undo();
        document.undo();
        document.undo();
        assertEquals(document.getText(), TEXT);
    }

    @Test
    public void statesAreAdded() throws Exception {
        document.addState(document.getRoot(), "c", StateType.STATE, POSITION, DiagramLayout.EMPTY);
        document.addState(document.getRoot(), "h", StateType.DEEP_HISTORY, null, DiagramLayout.EMPTY);
        assertEquals(document.getText(), TEXT.stripTrailing() + "\n<state id=\"c\"" + NAMESPACE + " md:pos=\""
                + POSITION.toXml() + "\"/>\n<history id=\"h\" type=\"deep\"/>\n");
        document.addTransition(document.getState("h"), new TransitionData(false, List.of(), null, List.of("c")));
        checkRuntime("a", "b", "c", "h");
    }

    @Test
    public void allStatesCanBeRemoved() throws Exception {
        document.removeStates(List.of(document.getState("a"), document.getState("b"), document.getState("b1")));
        assertTrue(document.isFragment());
        assertTrue(document.getStateIds().isEmpty());
        assertTrue(document.getText().contains("<!-- second -->"), document.getText());
        document.addState(document.getRoot(), "n", StateType.STATE, null, DiagramLayout.EMPTY);
        checkRuntime("n");
        document.undo();
        document.undo();
        assertEquals(document.getText(), TEXT);

        document = open("<state id='x'/>");
        document.removeState(document.getState("x"));
        assertEquals(document.getText(), "");
        document.addState(document.getRoot(), "n", StateType.STATE, null, DiagramLayout.EMPTY);
        assertEquals(document.getText(), "<state id=\"n\"/>\n");
    }

    @Test
    public void statesAreCopied() throws Exception {
        String copy = document.copy(List.of(document.getState("a")), Map.of(document.getState("a"), POSITION));
        document.paste(document.getRoot(), copy, null, DiagramLayout.EMPTY);
        assertNull(document.getState("a").getPosition());
        assertEquals(document.getState("a_2").getPosition(), POSITION);
        checkRuntime("a", "b", "a_2");
    }

    @Test
    public void contentIsChanged() throws Exception {
        document.setContent(document.getState("a"), "<onentry><log expr=\"1\"/></onentry>");
        document.renameState(document.getState("b"), "c", null);
        assertEquals(document.getState("a").getTransitions().getFirst().getData().targets(), List.of("c"));
        checkRuntime("a", "c");
        // These depend on the file that includes this one
        expectThrows(DocumentException.class, () -> document.setInitial(document.getState("c")));
        expectThrows(DocumentException.class, () -> document.setContent(document.getRoot(), "<datamodel/>"));
    }

    @Test
    public void otherPrefixIsUsed() throws DocumentException {
        document = open("<state id='a' xmlns:md='urn:other'/><state id='b'/>");
        document.setPositions(new DiagramLayout(Map.of(document.getState("b"), POSITION), Map.of(), Map.of()));
        assertEquals(document.getState("b").getPosition(), POSITION);
        assertTrue(document.getText().contains("md1:pos"), document.getText());
    }

    @Test
    public void otherFilesAreRefused() throws DocumentException {
        assertFalse(open("<scxml><state id='a'/></scxml>").isFragment());
        assertFalse(open("<!DOCTYPE scxml><scxml><state id='a'/></scxml>").isFragment());
        for (String text : List.of("<html/>", "<state id='a'>", "", "text <state/>", "<state/><state",
                "<transition event='x' target='b'/>", "<log expr='1'/><raise event='e'/>")) {
            expectThrows(DocumentException.class, () -> open(text));
        }
        assertTrue(expectThrows(DocumentException.class, () -> open("<onentry/><onexit/>")).getMessage()
                .contains("<onentry>, <onexit>"));
        // Only complete documents are accepted from the clipboard
        expectThrows(DocumentException.class,
                () -> document.paste(document.getRoot(), "<state id='n'/>", null, DiagramLayout.EMPTY));
    }
}
