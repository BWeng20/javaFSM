package com.bw.fsm.editor.view;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertThrows;
import static org.testng.Assert.assertTrue;

import com.bw.fsm.editor.document.DiagramLayout;
import com.bw.fsm.editor.document.ScxmlChecker;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.StateType;
import com.bw.fsm.editor.document.TextRange;
import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.editor.DialogHandler;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.Visual;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.HeadlessException;
import java.awt.Point;
import java.awt.datatransfer.Clipboard;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * Edits the diagram by events, works without a window.
 */
public class FsmGraphPanelTest {

    private static final String TEXT = """
            <scxml xmlns="http://www.w3.org/2005/07/scxml" version="1.0">
                <state id="a">
                    <transition event="e" target="b"/>
                    <state id="a1"><transition event="f" target="a2"/></state>
                    <state id="a2"/>
                </state>
                <state id="b"/>
            </scxml>
            """;

    private final List<String> messages = new ArrayList<>();
    /**
     * The transitions the user was asked for.
     */
    private final List<String> newTransitions = new ArrayList<>();
    private final List<TextRange> selectedRanges = new ArrayList<>();
    private String readOnlyReason;
    private int changes;
    private ScxmlDocument document;
    private FsmGraphPanel panel;
    private GraphPane pane;

    @BeforeMethod
    public void createPanel() throws Exception {
        changes = 0;
        messages.clear();
        newTransitions.clear();
        selectedRanges.clear();
        readOnlyReason = null;
        panel = new FsmGraphPanel(new FsmGraphPanel.Listener() {
            @Override
            public void documentChanged() {
                ++changes;
            }

            @Override
            public void message(String message) {
                messages.add(message);
            }

            @Override
            public void openIncludedFile(Path file, String stateId) {
                messages.add("open " + file.getFileName() + " " + stateId);
            }

            @Override
            public String getReadOnlyReason() {
                return readOnlyReason;
            }

            @Override
            public void elementSelected(TextRange range) {
                selectedRanges.add(range);
            }
        }) {
            @Override
            void addTransition(StateNode source, TransitionData data) {
                // There is no dialog without a window
                newTransitions.add(source.getId() + "->" + String.join(" ", data.targets()));
            }
        };
        pane = panel.getGraphPane();
        document = new ScxmlDocument(TEXT);
        panel.setDocument(document);
        pane.setSize(1000, 1000);
        paint();
    }

    private void paint() {
        Graphics2D g2 = new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB).createGraphics();
        pane.paint(g2);
        g2.dispose();
    }

    private Visual findVisual(String id) {
        return pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof StateVisual state && id.equals(state.getState().getId()))
                .findFirst().orElseThrow();
    }

    private Rectangle2D.Float getBounds(String id) {
        return findVisual(id).getAbsoluteBounds2D(null);
    }

    private void send(int type, double x, double y, int clicks) {
        send(type, x, y, clicks, 0);
    }

    private void send(int type, double x, double y, int clicks, int modifiers) {
        pane.dispatchEvent(new MouseEvent(pane, type, 0, InputEvent.BUTTON1_DOWN_MASK | modifiers, (int) x, (int) y, clicks, false,
                MouseEvent.BUTTON1));
    }

    private void doubleClick(double x, double y) {
        send(MouseEvent.MOUSE_PRESSED, x, y, 2);
        send(MouseEvent.MOUSE_RELEASED, x, y, 2);
        send(MouseEvent.MOUSE_CLICKED, x, y, 2);
        paint();
    }

    private void drag(double x, double y, double toX, double toY) {
        send(MouseEvent.MOUSE_PRESSED, x, y, 1);
        send(MouseEvent.MOUSE_DRAGGED, (x + toX) / 2, (y + toY) / 2, 0);
        send(MouseEvent.MOUSE_DRAGGED, toX, toY, 0);
        send(MouseEvent.MOUSE_RELEASED, toX, toY, 1);
        paint();
    }

    /**
     * Draws a line with Shift + drag.
     */
    private void connect(double... points) {
        int shift = InputEvent.SHIFT_DOWN_MASK;
        send(MouseEvent.MOUSE_PRESSED, points[0], points[1], 1, shift);
        for (int i = 2; i < points.length; i += 2) {
            send(MouseEvent.MOUSE_DRAGGED, points[i], points[i + 1], 0, shift);
            paint();
        }
        send(MouseEvent.MOUSE_RELEASED, points[points.length - 2], points[points.length - 1], 1, shift);
        paint();
    }

    private Visual getStart() {
        return pane.getModel().getVisuals().stream().filter(StartVisual.class::isInstance).findFirst().orElseThrow();
    }

    private void sendWheel(int modifiers) {
        pane.dispatchEvent(new MouseWheelEvent(pane, MouseEvent.MOUSE_WHEEL, 0, modifiers, 10, 10, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
    }

    @Test
    public void wheelScrollsOrZooms() {
        JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, pane);
        scrollPane.setSize(80, 80);
        scrollPane.doLayout();
        scrollPane.getViewport().doLayout();
        sendWheel(0);
        Point position = scrollPane.getViewport().getViewPosition();
        assertEquals(position, new Point(0, 60));
        assertEquals(pane.getGraphConfiguration()._scale, 1f);

        sendWheel(InputEvent.CTRL_DOWN_MASK);
        float scale = pane.getGraphConfiguration()._scale;
        assertTrue(scale < 1);
        // The point below the mouse keeps its distance to the border of the window.
        assertEquals(scrollPane.getViewport().getViewPosition().y, position.y + Math.round(10 * scale) - 10);
    }

    @Test
    public void zoomIsLimited() {
        JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, pane);
        scrollPane.setSize(200, 100);
        scrollPane.doLayout();
        scrollPane.getViewport().doLayout();
        panel.fitToWindow();
        float scale = pane.getGraphConfiguration()._scale;
        assertTrue(scale < 1);
        assertTrue(pane.getPreferredSize().width <= 200 && pane.getPreferredSize().height <= 100,
                pane.getPreferredSize().toString());
        panel.zoom(1);
        assertEquals(pane.getGraphConfiguration()._scale, scale + 0.1f, 0.001f);
        panel.resetZoom();
        assertEquals(pane.getGraphConfiguration()._scale, 1f);
        for (int i = 0; i < 20; ++i) {
            panel.zoom(-1);
        }
        assertEquals(pane.getGraphConfiguration()._scale, 0.1f);

        // Small diagrams are not enlarged
        scrollPane.setSize(5000, 5000);
        panel.fitToWindow();
        assertEquals(pane.getGraphConfiguration()._scale, 1f);
    }

    @Test
    public void draggedStateIsStored() {
        Rectangle2D.Float a = getBounds("a");
        Rectangle2D.Float b = getBounds("b");
        drag(b.getCenterX(), b.getCenterY(), b.getCenterX() + 30, b.getCenterY() + 40);

        assertEquals(changes, 1);
        assertEquals(document.getState("b").getPosition().bounds(),
                new Rectangle2D.Float(b.x + 30, b.y + 40, b.width, b.height));
        // The others keep their place
        assertEquals(document.getState("a").getPosition().bounds(), a);
        assertNotNull(document.getRoot().getStartPosition());
        assertEquals(getBounds("a"), a);
        assertSame(pane.getSelectedVisual(), findVisual("b"));

        // The size must not change with each move
        for (int i = 0; i < 3; ++i) {
            Rectangle2D.Float bounds = getBounds("b");
            drag(bounds.getCenterX(), bounds.getCenterY(), bounds.getCenterX() + 5, bounds.getCenterY());
        }
        assertEquals(document.getState("b").getPosition().bounds(),
                new Rectangle2D.Float(b.x + 45, b.y + 40, b.width, b.height));
    }

    @Test
    public void clickChangesNothing() {
        Rectangle2D.Float b = getBounds("b");
        drag(b.getCenterX(), b.getCenterY(), b.getCenterX(), b.getCenterY());
        assertEquals(changes, 0);
        assertFalse(document.isModified());
    }

    @Test
    public void innerStatesAreEdited() {
        Rectangle2D.Float a = getBounds("a");
        doubleClick(a.getCenterX(), a.getCenterY() + 20);
        assertEquals(panel.getLevel(), document.getState("a"));

        Rectangle2D.Float a2 = getBounds("a2");
        drag(a2.getCenterX(), a2.getCenterY(), a2.getCenterX() + 10, a2.getCenterY());
        assertEquals(document.getState("a2").getPosition().position().x, a2.x + 10);
        assertEquals(panel.getLevel(), document.getState("a"));

        document.undo();
        panel.refresh();
        assertEquals(panel.getLevel(), document.getState("a"));
        assertEquals(getBounds("a2"), a2);

        // Without inner states, the level doesn't exist anymore.
        pane.setSelectedVisual(findVisual("a1"));
        panel.deleteSelected();
        pane.setSelectedVisual(findVisual("a2"));
        panel.deleteSelected();
        assertEquals(panel.getLevel(), document.getRoot());
    }

    @Test
    public void nameIsEditedInPlace() {
        Rectangle2D.Float b = getBounds("b");
        doubleClick(b.getCenterX(), b.y + 10);
        JTextField field = null;
        for (Component component : pane.getComponents()) {
            field = (JTextField) component;
        }
        assertNotNull(field);
        field.setText("aMuchLongerNameThanBefore");
        for (var listener : field.getKeyListeners()) {
            listener.keyTyped(new KeyEvent(field, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, '\n'));
        }
        assertEquals(changes, 1);
        assertEquals(pane.getComponentCount(), 0);
        assertEquals(document.getState("a").getTransitions().getFirst().getData().targets(),
                List.of("aMuchLongerNameThanBefore"));
        assertTrue(getBounds("aMuchLongerNameThanBefore").width > b.width);
    }

    @Test
    public void connectorIsMoved() {
        TransitionVisual transition = getTransition();
        ConnectorVisual target = transition.getTargetConnectors().getFirst();
        Rectangle2D.Float b = getBounds("b");
        pane.setSelectedVisual(transition);
        Point2D.Float position = new Point2D.Float();
        target.getControlPosition(position);
        drag(position.x, position.y, b.getCenterX(), b.getMaxY());

        TransitionNode node = document.getState("a").getTransitions().getFirst();
        assertEquals(node.getTargetPositions().size(), 1);
        assertEquals(node.getTargetPositions().getFirst().y, b.height, 1);
        assertEquals(node.getTargetPositions().getFirst().x, b.width / 2, 1);
    }

    @Test
    public void transitionsAreDrawn() {
        Rectangle2D.Float a = getBounds("a");
        Rectangle2D.Float b = getBounds("b");
        connect(b.getCenterX(), b.getCenterY(), 900, 900, a.getCenterX(), a.getCenterY());
        assertEquals(newTransitions, List.of("b->a"));
        // Outside of all states
        connect(b.getCenterX(), b.getCenterY(), 900, 900);
        // Only a click with a small movement
        connect(b.getCenterX(), b.getCenterY(), b.getCenterX() + 3, b.getCenterY());
        assertEquals(newTransitions.size(), 1);
        // To itself
        connect(b.getCenterX(), b.getCenterY(), 900, 900, b.getCenterX(), b.getCenterY());
        assertEquals(newTransitions, List.of("b->a", "b->b"));
        // No state was moved
        assertFalse(document.isModified());
        assertEquals(getBounds("b"), b);

        // The next drag without Shift moves the state
        drag(b.getCenterX(), b.getCenterY(), b.getCenterX() + 30, b.getCenterY());
        assertEquals(getBounds("b").x, b.x + 30);
        assertEquals(newTransitions.size(), 2);
    }

    @Test
    public void historyIsConnectedWithoutDialog() throws Exception {
        document = new ScxmlDocument("""
                <scxml><state id="a"><history id="h"/><state id="a1"/><final id="f"/></state></scxml>""");
        panel.setDocument(document);
        Rectangle2D.Float a = getBounds("a");
        doubleClick(a.getCenterX(), a.getCenterY() + 20);
        Rectangle2D.Float h = getBounds("h");
        Rectangle2D.Float a1 = getBounds("a1");
        connect(h.getCenterX(), h.getCenterY(), a1.getCenterX(), a1.getCenterY());
        assertEquals(document.getState("h").getTransitions().getFirst().getData().targets(), List.of("a1"));
        assertTrue(newTransitions.isEmpty());
    }

    @Test
    public void startArrowSetsInitialState() {
        Rectangle2D.Float start = getStart().getAbsoluteBounds2D(null);
        Rectangle2D.Float b = getBounds("b");
        connect(start.getCenterX(), start.getCenterY(), b.getCenterX(), b.getCenterY());
        assertEquals(document.getRoot().getInitialIds(), List.of("b"));
        assertEquals(changes, 1);

        // The same with the end of the arrow
        TransitionVisual arrow = pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual t && t.getTransition() == null)
                .map(TransitionVisual.class::cast).findFirst().orElseThrow();
        dropTarget(arrow, "a");
        assertEquals(document.getRoot().getInitialIds(), List.of("a"));
        assertTrue(messages.isEmpty());
    }

    private void dropTarget(TransitionVisual transition, String id) {
        pane.setSelectedVisual(transition);
        Point2D.Float position = new Point2D.Float();
        transition.getTargetConnectors().getFirst().getControlPosition(position);
        Rectangle2D.Float state = getBounds(id);
        drag(position.x, position.y, state.getCenterX(), state.getCenterY());
    }

    @Test
    public void droppedConnectorChangesTarget() throws Exception {
        document.addState(document.getRoot(), "c", StateType.STATE, null, DiagramLayout.EMPTY);
        document.setTargetPositions(document.getState("a").getTransitions().getFirst(), List.of(new Point2D.Float(0, 5)));
        panel.refresh();
        paint();
        dropTarget(getTransition(), "c");
        TransitionNode transition = document.getState("a").getTransitions().getFirst();
        assertEquals(transition.getData(), new TransitionData(false, List.of("e"), null, List.of("c")));
        // The position at the old target doesn't fit anymore
        assertTrue(transition.getTargetPositions().isEmpty());
    }

    private TransitionVisual getTransition() {
        return pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual t && t.getTransition() != null)
                .map(TransitionVisual.class::cast).findFirst().orElseThrow();
    }

    @Test
    public void startConnectorIsRestored() {
        TransitionVisual start = pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual t && t.getTransition() == null)
                .map(TransitionVisual.class::cast).findFirst().orElseThrow();
        pane.setSelectedVisual(start);
        Point2D.Float position = new Point2D.Float();
        start.getTargetConnectors().getFirst().getControlPosition(position);
        drag(position.x, position.y, position.x, position.y + 20);
        assertFalse(document.isModified());
        assertEquals(messages.size(), 1);
    }

    @Test
    public void controlPointIsMoved() throws Exception {
        document.setControlPoints(document.getState("a").getTransitions().getFirst(), List.of(new Point2D.Float(300, 400)));
        panel.refresh();
        paint();
        pane.setSelectedVisual(getTransition());
        drag(300, 400, 320, 430);
        assertEquals(document.getState("a").getTransitions().getFirst().getControlPoints(),
                List.of(new Point2D.Float(320, 430)));
    }

    @Test
    public void transitionIsEditedInDialog() {
        List<Runnable> accept = new ArrayList<>();
        pane.setDialogHandler(new TestDialogHandler(accept));
        pane.editVisual(getTransition());
        assertEquals(accept.size(), 1);
        // Nothing was entered
        accept.getFirst().run();
        assertFalse(document.isModified());
    }

    @Test
    public void contentIsEditedInDialog() {
        List<Runnable> accept = new ArrayList<>();
        List<JComponent> editors = new ArrayList<>();
        pane.setDialogHandler(new DialogHandler() {
            @Override
            public void openEditor(GraphPane pane, String title, JComponent editor, Runnable ok, Runnable cancel) {
                assertEquals(title, "Content of \"b\"");
                accept.add(ok);
                editors.add(editor);
            }

            @Override
            public void closeEditor() {
                // Nothing is open
            }
        });
        Rectangle2D.Float b = getBounds("b");
        doubleClick(b.getCenterX(), b.getMaxY() - 10);
        ((ContentForm) editors.getFirst()).setContent("<onentry/>");
        accept.getFirst().run();
        assertEquals(document.getContent(document.getState("b")), "<onentry/>");
        assertEquals(changes, 1);
    }

    private void ctrlDrag(double x, double y, double toX, double toY) {
        int ctrl = InputEvent.CTRL_DOWN_MASK;
        send(MouseEvent.MOUSE_PRESSED, x, y, 1, ctrl);
        if (x != toX || y != toY) {
            send(MouseEvent.MOUSE_DRAGGED, toX, toY, 0, ctrl);
            paint();
        }
        send(MouseEvent.MOUSE_RELEASED, toX, toY, 1, ctrl);
        paint();
    }

    private void createFourStates() throws Exception {
        document = new ScxmlDocument("""
                <scxml xmlns:md="http://berndwengenroth.de/GraphExtension/1.0" md:start-pos="10 60 5 55 10 10">
                    <state id="a" md:pos="50 20 50 20 50 80">
                        <transition event="e" target="b" md:path-control-pos="130 60"/>
                        <transition event="f" target="c" md:path-control-pos="75 120"/>
                    </state>
                    <state id="b" md:pos="150 20 150 20 50 80"/>
                    <state id="c" md:pos="50 150 50 150 50 80"/>
                    <state id="d" md:pos="300 150 300 150 50 80"/>
                </scxml>""");
        panel.setDocument(document);
        paint();
    }

    @Test
    public void severalStatesAreMoved() throws Exception {
        createFourStates();
        String original = document.getText();
        // Does not contain the lower ones completely
        ctrlDrag(30, 5, 250, 170);
        assertEquals(pane.getSelectedVisuals().size(), 2);
        ctrlDrag(320, 200, 320, 200);
        assertEquals(pane.getSelectedVisuals().size(), 3);
        ctrlDrag(320, 200, 320, 200);
        assertEquals(pane.getSelectedVisuals().size(), 2);
        assertFalse(document.isModified());

        drag(75, 70, 95, 80);
        assertEquals(changes, 1);
        assertEquals(getBounds("a"), new Rectangle2D.Float(70, 30, 50, 80));
        assertEquals(getBounds("b"), new Rectangle2D.Float(170, 30, 50, 80));
        assertEquals(getBounds("c"), new Rectangle2D.Float(50, 150, 50, 80));
        List<TransitionNode> transitions = document.getState("a").getTransitions();
        assertEquals(transitions.get(0).getControlPoints(), List.of(new Point2D.Float(150, 70)));
        // Only one end was moved
        assertEquals(transitions.get(1).getControlPoints(), List.of(new Point2D.Float(75, 120)));
        assertEquals(pane.getSelectedVisuals().size(), 2);
        document.undo();
        assertEquals(document.getText(), original);
        panel.refresh();

        // They stay inside of the diagram
        drag(170, 70, 20, 70);
        assertEquals(getBounds("a").x, 0f);
        assertEquals(getBounds("b").x, 100f);

        // A click selects only one
        double x = getBounds("a").getCenterX();
        double y = getBounds("a").getCenterY();
        send(MouseEvent.MOUSE_PRESSED, x, y, 1);
        send(MouseEvent.MOUSE_RELEASED, x, y, 1);
        assertEquals(pane.getSelectedVisuals(), List.of(findVisual("a")));
    }

    @Test
    public void sizeIsChanged() throws Exception {
        createFourStates();
        document.setSourcePosition(document.getState("a").getTransitions().getFirst(), new Point2D.Float(50, 40));
        document.setTargetPositions(document.getState("a").getTransitions().get(1), List.of(new Point2D.Float(25, 0)));
        panel.refresh();
        paint();
        changes = 0;
        drag(98, 98, 148, 178);
        assertEquals(changes, 1);
        assertEquals(getBounds("a"), new Rectangle2D.Float(50, 20, 100, 160));
        assertEquals(getBounds("b"), new Rectangle2D.Float(150, 20, 50, 80));
        // The end of the arrow is still at the border
        assertEquals(document.getState("a").getTransitions().getFirst().getSourcePosition(), new Point2D.Float(100, 80));
        assertEquals(document.getState("a").getTransitions().get(1).getTargetPositions(), List.of(new Point2D.Float(25, 0)));

        // Not smaller than needed, also together with others
        panel.selectAll();
        drag(148, 178, 10, 10);
        assertEquals(getBounds("a").width, pane.getGraphConfiguration()._scale * 50);
        assertTrue(getBounds("a").height > 50 && getBounds("a").height < 100, getBounds("a").toString());
        assertEquals(getBounds("b"), new Rectangle2D.Float(150, 20, 50, 80));
        document.undo();
        panel.refresh();
        assertEquals(getBounds("a").height, 160f);
    }

    @Test
    public void severalStatesAreCopiedAndDeleted() throws Exception {
        createFourStates();
        panel.setClipboard(new Clipboard("test"));
        panel.paste();
        assertFalse(document.isModified());
        ctrlDrag(30, 5, 250, 170);
        panel.copy();
        panel.paste();
        paint();
        assertEquals(document.getStateIds().size(), 6);
        assertEquals(getBounds("a_2"), new Rectangle2D.Float(70, 40, 50, 80));
        assertEquals(pane.getSelectedVisuals().size(), 2);
        assertTrue(messages.getLast().startsWith("Renamed: a → a_2"), messages.toString());

        // The copies are selected
        panel.deleteSelected();
        assertEquals(document.getStateIds().size(), 4);
        panel.selectAll();
        panel.deleteSelected();
        assertTrue(document.getStateIds().isEmpty());
        document.undo();
        assertEquals(document.getStateIds().size(), 4);
    }

    @Test
    public void includedStatesAreNotMoved() throws Exception {
        Path folder = Files.createTempDirectory("include");
        Path file = folder.resolve("part.xml");
        try {
            Files.writeString(file, "<state id='i'><transition event='x' target='a'/></state>");
            document = new ScxmlDocument("""
                    <scxml><state id="a"/><include href="part.xml" parse="text"/></scxml>""", folder.resolve("main.scxml"));
            panel.setDocument(document);
            paint();
            Rectangle2D.Float i = getBounds("i");
            drag(i.getCenterX(), i.getCenterY(), i.getCenterX() + 40, i.getCenterY());
            assertFalse(document.isModified());
            assertEquals(getBounds("i"), i);
            assertTrue(messages.getLast().contains("part.xml"), messages.toString());
            // It can be opened instead
            send(MouseEvent.MOUSE_PRESSED, i.getCenterX(), i.getCenterY(), 1);
            send(MouseEvent.MOUSE_RELEASED, i.getCenterX(), i.getCenterY(), 1);
            JPopupMenu menu = panel.createPopup(new Point2D.Float());
            assertFalse(menu.getComponent(0).isEnabled());
            ((JMenuItem) menu.getComponent(1)).doClick(0);
            assertEquals(messages.getLast(), "open part.xml i");
            // No editor is opened
            pane.setDialogHandler(new TestDialogHandler(new ArrayList<>()));
            doubleClick(i.getCenterX(), i.y + 10);
            doubleClick(i.getCenterX(), i.getMaxY() - 20);
            assertEquals(pane.getComponentCount(), 0);

            connect(i.getCenterX(), i.getCenterY(), 900, 900, getBounds("a").getCenterX(), getBounds("a").getCenterY());
            assertTrue(newTransitions.isEmpty());
            connect(getBounds("a").getCenterX(), getBounds("a").getCenterY(), 900, 900,
                    getBounds("i").getCenterX(), getBounds("i").getCenterY());
            assertEquals(newTransitions, List.of("a->i"));
        } finally {
            Files.deleteIfExists(file);
            Files.delete(folder);
        }
    }

    @Test
    public void fragmentIsEdited() throws Exception {
        document = ScxmlDocument.open("<state id='a'><transition event='x' target='b'/></state>\n<state id='b'/>\n",
                Path.of("part.xml"), List.of());
        panel.setDocument(document);
        paint();
        assertTrue(pane.getModel().getVisuals().stream().noneMatch(StartVisual.class::isInstance));
        Rectangle2D.Float a = getBounds("a");
        drag(a.getCenterX(), a.getCenterY(), a.getCenterX() + 40, a.getCenterY() + 100);
        assertEquals(getBounds("a").x, a.x + 40);
        assertTrue(document.isFragment());
        panel.showState("b");
        assertEquals(((StateVisual) pane.getSelectedVisual()).getState(), document.getState("b"));
        panel.showState("unknown");
        panel.editContent();
        assertTrue(messages.getLast().contains("part of a state machine"), messages.toString());
    }

    private List<Rectangle2D.Float> getTexts() {
        return pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual transition && transition.hasText())
                .map(visual -> ((StateVisual) ((TransitionVisual) visual).getSourceVisual())
                        .getTextBounds((TransitionVisual) visual)).toList();
    }

    private void checkTexts(int count) {
        List<Rectangle2D.Float> texts = getTexts();
        assertEquals(texts.size(), count);
        for (int i = 0; i < texts.size(); ++i) {
            for (int j = 0; j < i; ++j) {
                assertFalse(texts.get(i).intersects(texts.get(j)), texts.get(i) + " and " + texts.get(j));
            }
        }
    }

    @Test
    public void textsDontCoverEachOther() throws Exception {
        String transitions = """
                <transition event="e1.long.name" cond="x &gt; 1" target="b"/><transition event="e2" target="c"/>
                <transition event="e3" target="b"/><transition event="e4" cond="y" target="d"/>
                <transition event="e5" target="d"/><transition event="e6" cond="z" target="c"/>
                """;
        document = new ScxmlDocument("<scxml><state id='a'>" + transitions + "</state><state id='b'>"
                + "<transition event='back' cond='ok' target='a'/></state><state id='c'/><state id='d'/></scxml>");
        panel.setDocument(document);
        checkTexts(7);
        // There is enough space, so the size of the state is stored with the next change.
        Rectangle2D.Float a = getBounds("a");
        assertTrue(a.height > getBounds("c").height, a.toString());
        paint();
        drag(a.getCenterX(), a.getCenterY(), a.getCenterX() + 10, a.getCenterY());
        assertEquals(getBounds("a").height, a.height);
        checkTexts(7);

        // The stored states are too small and at all sides
        StringBuilder text = new StringBuilder("<scxml xmlns:md='http://berndwengenroth.de/GraphExtension/1.0'>"
                + "<state id='a' md:pos='300 300 300 300 60 80'>");
        Map<String, String> targets = Map.of("l", "50 300", "r", "550 300", "t", "300 50", "u", "300 600");
        targets.keySet().forEach(target -> text.append(transitions.replaceAll("target=\"\\w\"", "target='" + target + "'")));
        text.append("</state>");
        targets.forEach((id, position) -> text.append("<state id='").append(id).append("' md:pos='").append(position)
                .append(' ').append(position).append(" 60 80'/>"));
        document = new ScxmlDocument(text.append("</scxml>").toString());
        panel.setDocument(document);
        assertEquals(getBounds("a").height, 80f);
        checkTexts(24);
    }

    @Test
    public void problemIsShown() throws Exception {
        document = new ScxmlDocument("""
                <scxml>
                    <state id="a">
                        <state id="a1"><transition event="x" target="b"/><transition event="y" target="unknown"/></state>
                        <state id="a2"/>
                    </state>
                    <state id="b"/>
                </scxml>""");
        panel.setDocument(document);
        ProblemList list = new ProblemList(panel::show);
        assertFalse(list.isVisible());
        list.setProblems(ScxmlChecker.check(document));
        assertTrue(list.isVisible());
        assertEquals(list.getList().getModel().getSize(), 2);

        list.getList().setSelectedIndex(0);
        assertEquals(panel.getLevel(), document.getState("a"));
        assertSame(pane.getSelectedVisual(), getRows().get(1));
        list.getList().setSelectedIndex(1);
        assertSame(pane.getSelectedVisual(), findVisual("a2"));
        list.setActive(false);
        assertFalse(list.isVisible());
    }

    private List<TransitionRowVisual> getRows() {
        return pane.getModel().getVisuals().stream().filter(TransitionRowVisual.class::isInstance)
                .map(TransitionRowVisual.class::cast).toList();
    }

    @Test
    public void transitionsWithoutVisibleTargetAreListed() throws Exception {
        document = new ScxmlDocument("""
                <scxml>
                    <state id="a">
                        <state id="a1">
                            <transition event="stay"/>
                            <transition event="leave" target="b"/>
                            <transition event="up" target="a"/>
                            <transition event="visible" target="a2"/>
                            <transition target="unknown"/>
                        </state>
                        <state id="a2"/>
                    </state>
                    <state id="b"/>
                </scxml>""");
        panel.setDocument(document);
        assertTrue(getRows().isEmpty());
        Rectangle2D.Float a = getBounds("a");
        doubleClick(a.getCenterX(), a.getCenterY() + 20);
        List<TransitionNode> transitions = document.getState("a1").getTransitions();
        assertEquals(getRows().stream().map(TransitionRowVisual::getTransition).toList(),
                List.of(transitions.get(0), transitions.get(1), transitions.get(2), transitions.get(4)));

        // Each line is found at its own position
        for (TransitionRowVisual row : getRows()) {
            Rectangle2D.Float bounds = row.getAbsoluteBounds2D(null);
            double y = bounds.getMaxY() - 4;
            send(MouseEvent.MOUSE_PRESSED, bounds.x + 20, y, 1);
            send(MouseEvent.MOUSE_RELEASED, bounds.x + 20, y, 1);
            assertSame(pane.getSelectedVisual(), row);
        }

        // It can't be moved, but it follows the state
        TransitionRowVisual row = getRows().get(1);
        Rectangle2D.Float bounds = row.getAbsoluteBounds2D(null);
        drag(bounds.x + 20, bounds.getMaxY() - 4, bounds.x + 90, bounds.getMaxY() + 50);
        assertFalse(document.isModified());
        assertEquals(row.getAbsoluteBounds2D(null), bounds);
        Rectangle2D.Float a1 = getBounds("a1");
        drag(a1.getCenterX(), a1.getCenterY(), a1.getCenterX() + 30, a1.getCenterY());
        assertEquals(getRows().get(1).getAbsoluteBounds2D(null).x, bounds.x + 30, 0.01);

        List<Runnable> accept = new ArrayList<>();
        pane.setDialogHandler(new TestDialogHandler(accept));
        bounds = getRows().get(1).getAbsoluteBounds2D(null);
        doubleClick(bounds.x + 20, bounds.getMaxY() - 4);
        assertEquals(accept.size(), 1);

        pane.setSelectedVisual(getRows().getFirst());
        panel.deleteSelected();
        assertEquals(getRows().size(), 3);
        assertEquals(document.getState("a1").getTransitions().getFirst().getData().events(), List.of("leave"));
    }

    @Test
    public void newStateDoesNotMoveOthers() throws Exception {
        Rectangle2D.Float a = getBounds("a");
        Rectangle2D.Float b = getBounds("b");
        panel.addState(document.getRoot(), "c", StateType.FINAL, new Point2D.Float(500, 300));
        panel.refresh();
        assertEquals(getBounds("a"), a);
        assertEquals(getBounds("b"), b);
        assertEquals(document.getState("c").getPosition().position(), new Point2D.Float(500, 300));
        assertEquals(document.getState("c").getType(), StateType.FINAL);
        document.undo();
        assertEquals(document.getText(), TEXT);

        // A history is not possible at the top level, but inside of a state
        panel.addState(document.getState("a"), "h", StateType.DEEP_HISTORY, new Point2D.Float(10, 10));
        assertEquals(document.getState("h").getType(), StateType.DEEP_HISTORY);
    }

    @Test
    public void stateGrowsWithFirstInnerState() throws Exception {
        document = new ScxmlDocument("""
                <scxml xmlns:md="http://berndwengenroth.de/GraphExtension/1.0" md:start-pos="10 60 5 55 10 10">
                    <state id="a" md:pos="50 20 50 20 50 80">
                        <transition event="e" target="b" md:source-pos="50 40" md:target-pos="0 20" md:path-control-pos="130 60"/>
                    </state>
                    <state id="b" md:pos="150 20 150 20 50 80"/>
                    <state id="c" md:pos="50 150 50 150 50 80"/>
                </scxml>""");
        String original = document.getText();
        panel.setDocument(document);
        paint();
        assertEquals(getBounds("a"), new Rectangle2D.Float(50, 20, 50, 80));
        panel.addState(document.getState("a"), "a1", StateType.STATE, null);
        panel.refresh();
        paint();

        Rectangle2D.Float a = getBounds("a");
        assertTrue(a.width >= 200 && a.height >= 200, a.toString());
        // The frame contains the image
        ModelPrimitive image = findVisual("a").getPrimitiveOf(ModelPrimitive.class);
        assertTrue(a.contains(findVisual("a").getAbsoluteBoundsOfPrimitive(null, image)));
        // The others make room
        assertEquals(getBounds("b"), new Rectangle2D.Float(150 + a.width - 50, 20, 50, 80));
        assertEquals(getBounds("c"), new Rectangle2D.Float(50, 150 + a.height - 80, 50, 80));
        TransitionNode transition = document.getState("a").getTransitions().getFirst();
        assertEquals(transition.getSourcePosition(), new Point2D.Float(a.width, a.height / 2));
        assertEquals(transition.getTargetPositions(), List.of(new Point2D.Float(0, 20)));
        assertEquals(transition.getControlPoints(), List.of(new Point2D.Float(130 + a.width - 50, 60)));

        document.undo();
        assertEquals(document.getText(), original);
    }

    @Test
    public void storedSizeIsTooSmall() throws Exception {
        document = new ScxmlDocument("""
                <scxml xmlns:md="http://berndwengenroth.de/GraphExtension/1.0">
                    <state id="a" md:pos="50 20 50 20 50 80">
                        <transition event="e" target="b" md:source-pos="50 40"/>
                        <state id="a1"/>
                    </state>
                    <state id="b" md:pos="500 20 500 20 50 80"/>
                </scxml>""");
        panel.setDocument(document);
        paint();
        Rectangle2D.Float a = getBounds("a");
        assertTrue(a.width >= 200 && a.height >= 200, a.toString());
        Point2D.Float source = new Point2D.Float();
        getTransition().getSourceConnector().getControlPosition(source);
        assertEquals(source, new Point2D.Float(a.x + a.width, a.y + a.height / 2));

        // The moved end stays where it was dropped
        pane.setSelectedVisual(getTransition());
        drag(source.x, source.y, source.x, source.y + 50);
        getTransition().getSourceConnector().getControlPosition(source);
        assertEquals(source.x, a.x + a.width, 1);
        assertEquals(source.y, a.y + a.height / 2 + 50, 1);
    }

    @Test
    public void statesAreArranged() throws Exception {
        String text = """
                <scxml>
                    <state id="a"><transition event="skip" target="c"/><transition event="next" target="b"/></state>
                    <state id="b"><transition event="next" target="c"/><transition event="log"/></state>
                    <state id="c"><transition event="back" target="a"/></state>
                    <state id="alone"/>
                </scxml>""";
        document = new ScxmlDocument(text);
        panel.setDocument(document);
        paint();
        assertArranged();

        // The drag stores everything, so the others stay as they are.
        List<Rectangle2D.Float> bounds = List.of(getBounds("a"), getBounds("b"), getBounds("c"));
        TransitionNode skip = document.getState("a").getTransitions().getFirst();
        assertTrue(skip.getControlPoints().isEmpty());
        Rectangle2D.Float alone = getBounds("alone");
        drag(alone.getCenterX(), alone.getCenterY(), alone.getCenterX() + 300, alone.getCenterY() + 50);
        assertEquals(List.of(getBounds("a"), getBounds("b"), getBounds("c")), bounds);
        assertArranged();
        boolean hasPath = document.getState("a").getTransitions().getFirst().getControlPoints().size() > 1
                || document.getState("c").getTransitions().getFirst().getControlPoints().size() > 1;
        assertTrue(hasPath, document.getText());

        panel.arrangeStates();
        assertFalse(document.getText().contains("pos="), document.getText());
        assertEquals(getBounds("alone"), alone);
        document.undo();
        panel.refresh();
        assertEquals(getBounds("alone").x, alone.x + 300, 0.01);
    }

    /**
     * All states are in one row, and no transition passes a state.
     */
    private void assertArranged() {
        assertTrue(getBounds("a").getMaxX() < getBounds("b").x);
        assertTrue(getBounds("b").getMaxX() < getBounds("c").x);
        assertTrue(getBounds("alone").y > getBounds("b").getMaxY());
        for (Visual visual : pane.getModel().getVisuals()) {
            if (visual instanceof TransitionVisual transition) {
                for (String id : List.of("a", "b", "c", "alone")) {
                    Visual state = findVisual(id);
                    Rectangle2D.Float inner = getBounds(id);
                    boolean isEnd = transition.isConnectedTo(state);
                    // Some points inside of the state
                    for (float part = 0.25f; !isEnd && part < 1; part += 0.25f) {
                        assertFalse(transition.containsPoint(inner.x + inner.width * part, inner.y + inner.height * part),
                                "Passes " + id);
                    }
                }
            }
        }
    }

    /**
     * Collects the actions of the Ok button.
     */
    private record TestDialogHandler(List<Runnable> accept) implements DialogHandler {

        @Override
        public void openEditor(GraphPane pane, String title, JComponent editor, Runnable ok, Runnable cancel) {
            accept.add(ok);
        }

        @Override
        public void closeEditor() {
            // Nothing is open
        }
    }

    @Test
    public void selectedStateIsDeleted() {
        pane.setSelectedVisual(findVisual("b"));
        panel.deleteSelected();
        StateNode root = document.getRoot();
        assertEquals(root.getChildren().size(), 1);
        assertTrue(document.getState("a").getTransitions().isEmpty());
    }

    @Test
    public void changedTextKeepsLevelAndSelection() throws Exception {
        panel.showState("a2");
        assertEquals(panel.getLevel().getId(), "a");
        selectedRanges.clear();

        ScxmlDocument newDocument = new ScxmlDocument(TEXT.replace("<state id=\"a\">", "<!-- new --><state id=\"a\">"));
        panel.updateDocument(newDocument);
        assertSame(panel.getLevel(), newDocument.getState("a"));
        assertSame(((StateVisual) pane.getSelectedVisual()).getState(), newDocument.getState("a2"));
        // Only restored, not selected by the user
        assertEquals(selectedRanges, List.of());

        // The shown state doesn't exist anymore.
        panel.updateDocument(new ScxmlDocument("<scxml version='1.0'><state id='x'/></scxml>"));
        assertEquals(panel.getLevel().getKind(), StateNode.Kind.SCXML);
    }

    @Test
    public void selectionHasTextRange() {
        Rectangle2D.Float bounds = getBounds("b");
        send(MouseEvent.MOUSE_PRESSED, bounds.getCenterX(), bounds.getCenterY(), 1);
        send(MouseEvent.MOUSE_RELEASED, bounds.getCenterX(), bounds.getCenterY(), 1);
        assertEquals(selectedRanges.size(), 1);
        assertEquals(TEXT.substring(selectedRanges.getFirst().start(), selectedRanges.getFirst().end()), "<state id=\"b\"/>");
    }

    @Test
    public void readOnlyDocumentIsNotChanged() {
        readOnlyReason = "locked";
        assertThrows(HeadlessException.class, () -> panel.arrangeStates());
        assertThrows(HeadlessException.class, () -> {
            panel.showState("b");
            panel.deleteSelected();
        });
        assertEquals(document.getText(), TEXT);
        assertEquals(changes, 0);

        readOnlyReason = null;
        panel.showState("b");
        panel.deleteSelected();
        assertEquals(changes, 1);
    }
}
