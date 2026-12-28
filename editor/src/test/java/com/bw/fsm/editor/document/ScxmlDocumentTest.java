package com.bw.fsm.editor.document;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.fsm.Fsm;
import com.bw.fsm.ScxmlReader;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ScxmlDocumentTest {

    private static final String TEXT = """
            <?xml version="1.0"?>
            <!-- <state id="comment"/> -->
            <scxml xmlns="http://www.w3.org/2005/07/scxml" xmlns:other="urn:other"
                   initial='a'  version="1.0">
                <other:state id="foreign"/>
                <state   id="a" other:pos="1">
                    <!-- kept -->
                    <transition event="done.state.b  x" cond="1 &lt; 2 &amp;&amp; In('b')" target="b"><log expr="'>'"/></transition>
                    <transition event="y" target="b c"/>
                </state>
                <state id="b">
                    <initial><transition target="b1"/></initial>
                    <onentry><script><![CDATA[ if (a < b) <state id="cdata"> ]]></script></onentry>
                    <transition target="a"/>
                    <state id="b1"/>
                    <history id="h" type="deep"><transition target="b1"/></history>
                </state>
                <final id="c"/>
            </scxml>
            """;

    private ScxmlDocument document;

    @BeforeMethod
    public void load() throws DocumentException {
        document = new ScxmlDocument(TEXT);
    }

    private static PosAndBounds at(float x, float y) {
        return new PosAndBounds(new Point2D.Float(x, y), new Rectangle2D.Float(x, y, 50, 80));
    }

    @Test
    public void structureIsRead() {
        assertEquals(document.getStateIds(), Set.of("a", "b", "b1", "h", "c"));
        assertEquals(document.getRoot().getInitialIds(), List.of("a"));
        StateNode b = document.getState("b");
        assertEquals(b.getInitial().getData().targets(), List.of("b1"));
        assertTrue(document.getState("h").isDeepHistory());
        TransitionData data = document.getState("a").getTransitions().getFirst().getData();
        assertEquals(data, new TransitionData(false, List.of("done.state.b", "x"), "1 < 2 && In('b')", List.of("b")));
    }

    @Test
    public void otherRootIsRejected() {
        expectThrows(DocumentException.class, () -> new ScxmlDocument("<html/>"));
        expectThrows(DocumentException.class, () -> new ScxmlDocument("<scxml><state></scxml>"));
    }

    @Test
    public void onlyTheLayoutIsChanged() throws DocumentException {
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), at(10.5f, 20)), Map.of(document.getRoot(), at(1, 2)), Map.of()));

        String expected = TEXT
                .replace("other:pos=\"1\">", "other:pos=\"1\" md:pos=\"10.5 20 10.5 20 50 80\">")
                .replace("version=\"1.0\">", "version=\"1.0\" xmlns:md=\"" + GraphExtension.NAMESPACE
                        + "\" md:start-pos=\"1 2 1 2 50 80\">");
        assertEquals(document.getText(), expected);
        assertEquals(document.getState("a").getPosition(), at(10.5f, 20));
        assertEquals(document.getRoot().getStartPosition(), at(1, 2));

        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), at(1, 1)), Map.of(), Map.of()));
        assertEquals(document.getText(), expected.replace("10.5 20 10.5 20", "1 1 1 1"));
    }

    @Test
    public void declaredPrefixIsUsed() throws DocumentException {
        document = new ScxmlDocument("<scxml xmlns:g='" + GraphExtension.NAMESPACE + "' xmlns:md='urn:x'><state id='a'/></scxml>");
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), at(1, 1)), Map.of(), Map.of()));
        assertTrue(document.getText().contains("<state id='a' g:pos=\"1 1 1 1 50 80\"/>"), document.getText());

        document = new ScxmlDocument("<scxml xmlns:md='urn:x'><state id='a'/></scxml>");
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), at(1, 1)), Map.of(), Map.of()));
        assertTrue(document.getText().contains("<state id='a' md1:pos=\"1 1 1 1 50 80\"/>"), document.getText());
    }

    @Test
    public void damagedLayoutIsIgnored() throws DocumentException {
        for (String value : List.of("", "1 2 3", "a b c d e f", "1 2 3 4 0 0", "1 2 3 4 NaN 5")) {
            document = new ScxmlDocument("<scxml xmlns:md='" + GraphExtension.NAMESPACE + "'><state id='a' md:pos='"
                    + value + "'/></scxml>");
            assertNull(document.getState("a").getPosition(), value);
        }
    }

    @Test
    public void transitionLayoutIsStored() throws DocumentException {
        document.setSourcePosition(document.getState("a").getTransitions().get(1), new Point2D.Float(1, 2));
        document.setTargetPositions(document.getState("a").getTransitions().get(1),
                List.of(new Point2D.Float(3, 4), new Point2D.Float(5.25f, -6)));
        document.setControlPoints(document.getState("a").getTransitions().get(1), List.of(new Point2D.Float(7, 8)));

        assertTrue(document.getText().contains("<transition event=\"y\" target=\"b c\" md:source-pos=\"1 2\" "
                + "md:target-pos=\"3 4 5.25 -6\" md:path-control-pos=\"7 8\"/>"), document.getText());
        TransitionNode transition = document.getState("a").getTransitions().get(1);
        assertEquals(transition.getSourcePosition(), new Point2D.Float(1, 2));
        assertEquals(transition.getTargetPositions().size(), 2);

        // Other targets have other positions
        TransitionData data = transition.getData();
        document.changeTransition(transition, new TransitionData(false, data.events(), null, List.of("b")));
        assertTrue(document.getText().contains("<transition event=\"y\" target=\"b\" md:source-pos=\"1 2\"/>"),
                document.getText());
    }

    @Test
    public void renameChangesReferences() throws DocumentException {
        document.renameState(document.getState("b"), "new", null);
        String expected = TEXT
                .replace("event=\"done.state.b  x\"", "event=\"done.state.new x\"")
                .replace("target=\"b\"", "target=\"new\"")
                .replace("target=\"b c\"", "target=\"new c\"")
                .replace("<state id=\"b\">", "<state id=\"new\">");
        assertEquals(document.getText(), expected);
        assertTrue(document.isUsedInExpressions("b"));
        assertFalse(document.isUsedInExpressions("c"));
    }

    @Test
    public void wrongNamesAreRejected() {
        for (String name : List.of("", "b", "x y", "1a", "a\"")) {
            expectThrows(DocumentException.class, () -> document.renameState(document.getState("a"), name, null));
        }
        assertEquals(document.getText(), TEXT);
    }

    @Test
    public void removedStateKeepsInnerStates() throws DocumentException {
        document.removeState(document.getState("b"));
        assertEquals(document.getStateIds(), Set.of("a", "b1", "c"));
        assertEquals(document.getState("b1").getParent(), document.getRoot());
        List<TransitionNode> transitions = document.getState("a").getTransitions();
        assertEquals(transitions.size(), 1);
        assertEquals(transitions.getFirst().getData().targets(), List.of("c"));

        document.removeState(document.getState("a"));
        assertEquals(document.getRoot().getInitialIds(), List.of());
        assertTrue(document.getText().contains("<other:state id=\"foreign\"/>"));
    }

    @Test
    public void statesAndTransitionsAreAdded() throws DocumentException {
        document.addState(document.getState("a"), "a1", StateType.STATE, null, DiagramLayout.EMPTY);
        document.addState(document.getState("c").getParent(), "d", StateType.STATE, at(1, 2), DiagramLayout.EMPTY);
        document.addTransition(document.getState("d"), new TransitionData(true, List.of("e"), "a < \"b\"", List.of("a1")));

        assertEquals(document.getState("a1").getParent(), document.getState("a"));
        assertEquals(document.getState("d").getPosition(), at(1, 2));
        assertEquals(document.getState("d").getTransitions().getFirst().getData(),
                new TransitionData(true, List.of("e"), "a < \"b\"", List.of("a1")));

        document.removeTransition(document.getState("d").getTransitions().getFirst());
        assertTrue(document.getState("d").getTransitions().isEmpty());

        expectThrows(DocumentException.class, () -> document.addState(document.getState("c"), "x", StateType.STATE, null, DiagramLayout.EMPTY));
        expectThrows(DocumentException.class, () -> document.addTransition(document.getState("a"),
                new TransitionData(false, List.of(), null, List.of("unknown"))));
        expectThrows(DocumentException.class, () -> document.addTransition(document.getState("a"),
                new TransitionData(false, List.of(), null, List.of())));
    }

    private void add(String parent, String id, StateType type) throws DocumentException {
        document.addState(parent == null ? document.getRoot() : document.getState(parent), id, type, null,
                DiagramLayout.EMPTY);
    }

    @Test
    public void allTypesAreAdded() throws DocumentException, IOException {
        add(null, "p", StateType.PARALLEL);
        add("p", "p1", StateType.STATE);
        add("p1", "f", StateType.FINAL);
        add("p1", "shallow", StateType.SHALLOW_HISTORY);
        add("p", "deep", StateType.DEEP_HISTORY);
        for (StateType type : StateType.values()) {
            assertTrue(document.getStateIds().stream().anyMatch(id -> document.getState(id).getType() == type));
        }
        assertTrue(document.getText().contains("<history id=\"deep\" type=\"deep\"/>"), document.getText());
        assertTrue(document.getText().contains("<history id=\"shallow\"/>"), document.getText());

        expectThrows(DocumentException.class, () -> add(null, "x", StateType.DEEP_HISTORY));
        expectThrows(DocumentException.class, () -> add("p", "x", StateType.FINAL));
        expectThrows(DocumentException.class, () -> add("f", "x", StateType.STATE));

        // A history has only a default transition
        StateNode deep = document.getState("deep");
        expectThrows(DocumentException.class, () -> document.addTransition(deep,
                new TransitionData(false, List.of("e"), null, List.of("p1"))));
        document.addTransition(deep, new TransitionData(false, List.of(), null, List.of("p1")));
        expectThrows(DocumentException.class, () -> document.addTransition(document.getState("deep"),
                new TransitionData(false, List.of(), null, List.of("p1"))));

        document.addTransition(document.getState("shallow"), new TransitionData(false, List.of(), null, List.of("f")));
        Fsm fsm = new ScxmlReader().parse_from_xml(document.getText());
        assertTrue(fsm.statesNames.get("p").is_parallel);
        assertTrue(fsm.statesNames.get("f").is_final);
        assertEquals(fsm.statesNames.get("p").history.size(), 1);
    }

    @Test
    public void typeIsChanged() throws DocumentException {
        document.changeType(document.getState("a"), StateType.PARALLEL);
        String expected = TEXT.replace("<state   id=\"a\"", "<parallel   id=\"a\"")
                .replace("target=\"b c\"/>\n    </state>", "target=\"b c\"/>\n    </parallel>");
        assertEquals(document.getText(), expected);

        document.changeType(document.getState("h"), StateType.SHALLOW_HISTORY);
        expected = expected.replace("<history id=\"h\" type=\"deep\">", "<history id=\"h\">");
        assertEquals(document.getText(), expected);
        document.changeType(document.getState("h"), StateType.STATE);
        document.changeType(document.getState("h"), StateType.DEEP_HISTORY);

        // The initial state is removed, but not the other content
        document.changeType(document.getState("b"), StateType.PARALLEL);
        assertNull(document.getState("b").getInitial());
        assertEquals(document.getState("b").getChildren().size(), 2);
        assertTrue(document.getText().contains("<![CDATA[ if (a < b) <state id=\"cdata\"> ]]>"));

        document.changeType(document.getState("c"), StateType.STATE);
        assertTrue(document.getText().contains("<state id=\"c\"/>"));
    }

    @Test
    public void wrongTypesAreRejected() throws DocumentException {
        for (StateType type : List.of(StateType.FINAL, StateType.SHALLOW_HISTORY)) {
            // Has transitions and is at the top level
            expectThrows(DocumentException.class, () -> document.changeType(document.getState("a"), type));
        }
        expectThrows(DocumentException.class, () -> document.changeType(document.getRoot(), StateType.STATE));
        assertEquals(document.getText(), TEXT);

        String content = "<scxml><state id='a'><initial><transition target='b'><log/></transition></initial>"
                + "<state id='b'><transition event='e' target='b'/></state><final id='f'/></state></scxml>";
        document = new ScxmlDocument(content);
        String message = expectThrows(DocumentException.class,
                () -> document.changeType(document.getState("a"), StateType.PARALLEL)).getMessage();
        assertTrue(message.contains("<initial>") && message.contains("<final>"), message);
        expectThrows(DocumentException.class, () -> document.changeType(document.getState("b"), StateType.DEEP_HISTORY));
        assertEquals(document.getText(), content);
    }

    @Test
    public void initialStateIsSet() throws DocumentException {
        assertTrue(document.getState("a").isInitial());
        assertFalse(document.getState("b").isInitial());
        document.setInitial(document.getState("b"));
        assertTrue(document.getState("b").isInitial());
        assertFalse(document.getState("a").isInitial());
        assertEquals(document.getText(), TEXT.replace("initial='a'", "initial=\"b\""));

        // The element is kept if there is one
        document.addState(document.getState("b"), "b2", StateType.STATE, null, DiagramLayout.EMPTY);
        document.setInitial(document.getState("b2"));
        assertTrue(document.getText().contains("<initial><transition target=\"b2\"/></initial>"), document.getText());

        // Without any definition, the first one is the initial state
        document.addState(document.getState("a"), "a1", StateType.SHALLOW_HISTORY, null, DiagramLayout.EMPTY);
        document.addState(document.getState("a"), "a2", StateType.STATE, null, DiagramLayout.EMPTY);
        document.addState(document.getState("a"), "a3", StateType.STATE, null, DiagramLayout.EMPTY);
        assertTrue(document.getState("a2").isInitial());
        String text = document.getText();
        document.setInitial(document.getState("a2"));
        assertEquals(document.getText(), text);
        document.setInitial(document.getState("a3"));
        assertEquals(document.getState("a").getInitialIds(), List.of("a3"));

        document.addState(document.getRoot(), "p", StateType.PARALLEL, null, DiagramLayout.EMPTY);
        document.addState(document.getState("p"), "p1", StateType.STATE, null, DiagramLayout.EMPTY);
        assertFalse(document.getState("p1").isInitial());
        expectThrows(DocumentException.class, () -> document.setInitial(document.getState("p1")));
    }

    @Test
    public void contentOfChangedTransitionIsKept() throws DocumentException {
        document.changeTransition(document.getState("a").getTransitions().getFirst(),
                new TransitionData(false, List.of("z"), null, List.of("b")));
        assertTrue(document.getText().contains("<transition event=\"z\" target=\"b\"><log expr=\"'>'\"/></transition>"),
                document.getText());
    }

    @Test
    public void changesCanBeReverted() throws DocumentException {
        assertFalse(document.canUndo());
        document.addState(document.getRoot(), "d", StateType.STATE, null, DiagramLayout.EMPTY);
        String changed = document.getText();
        assertTrue(document.isModified());
        document.undo();
        assertEquals(document.getText(), TEXT);
        assertFalse(document.isModified());
        assertNull(document.getState("d"));
        document.redo();
        assertEquals(document.getText(), changed);
        document.undo();
        document.removeState(document.getState("c"));
        assertFalse(document.canRedo());
    }

    @Test
    public void lineBreaksAreKept() throws DocumentException {
        document = new ScxmlDocument(TEXT.replace("\n", "\r\n"));
        document.addState(document.getRoot(), "d", StateType.STATE, null, DiagramLayout.EMPTY);
        document.addState(document.getState("d"), "d1", StateType.STATE, null, DiagramLayout.EMPTY);
        assertFalse(document.getText().replace("\r\n", "").contains("\n"), document.getText());
    }

    @Test
    public void runtimeReadsEditedText() throws DocumentException, IOException {
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), at(1, 1)), Map.of(document.getState("b"), at(1, 1)), Map.of()));
        document.setSourcePosition(document.getState("a").getTransitions().getFirst(), new Point2D.Float(1, 2));
        document.renameState(document.getState("b1"), "inner", at(2, 2));

        Fsm fsm = new ScxmlReader().parse_from_xml(document.getText());
        assertNotNull(fsm.statesNames.get("inner"));
        assertEquals(fsm.statesNames.get("a").transitions.size(), 2);
        assertEquals(fsm.statesNames.get("inner").parent, fsm.statesNames.get("b"));
    }
}
