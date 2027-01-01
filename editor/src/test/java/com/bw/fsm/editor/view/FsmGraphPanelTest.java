package com.bw.fsm.editor.view;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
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
import com.bw.graph.VisualModel;
import com.bw.graph.editor.DialogHandler;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.Visual;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import javax.swing.JButton;
import javax.swing.JViewport;
import java.awt.Container;
import java.awt.BorderLayout;
import java.awt.Rectangle;
import java.awt.Cursor;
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
import java.util.TreeMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.JLabel;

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

        // The whole diagram is moved if they are left of the origin
        drag(170, 70, 20, 70);
        assertEquals(getBounds("a").x, 10f);
        assertEquals(getBounds("b").x, 110f);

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

        List<String> texts = IntStream.range(0, 2).mapToObj(index -> ((JLabel) list.getList().getCellRenderer()
                .getListCellRendererComponent(list.getList(), list.getList().getModel().getElementAt(index), index, false,
                        false)).getText()).toList();
        assertEquals(texts, List.of("Error: a1: Unknown target \"unknown\"", "Warning: a2: The state can't be reached"));

        list.getList().setSelectedIndex(0);
        assertEquals(panel.getLevel(), document.getState("a"));
        assertSame(pane.getSelectedVisual(), getRows().get(1));
        list.getList().setSelectedIndex(1);
        assertSame(pane.getSelectedVisual(), findVisual("a2"));
        list.setActive(false);
        assertFalse(list.isVisible());
    }

    @Test
    public void elementAtTextPositionIsSelected() throws Exception {
        String text = """
                <scxml>
                    <datamodel/>
                    <state id="a">
                        <onentry><log label="in a"/></onentry>
                        <state id="a1"><transition event="x" target="a2"/><transition event="y" target="b"/></state>
                        <state id="a2"/>
                    </state>
                    <state id="b"/>
                </scxml>""";
        document = new ScxmlDocument(text);
        panel.setDocument(document);
        selectedRanges.clear();

        panel.selectAt(text.indexOf("in a"));
        assertEquals(panel.getLevel(), document.getRoot());
        assertSame(pane.getSelectedVisual(), findVisual("a"));
        // Opens the diagram that contains the state.
        panel.selectAt(text.indexOf("id=\"a2"));
        assertEquals(panel.getLevel(), document.getState("a"));
        assertSame(pane.getSelectedVisual(), findVisual("a2"));
        showInWindow(900, 700);
        pane.moveGraph(30, 20);
        GraphPane.ViewPosition position = pane.getViewPosition();
        VisualModel model = pane.getModel();
        panel.selectAt(text.indexOf("event=\"x"));
        // The same diagram, at the position where the user has moved it.
        assertSame(pane.getModel(), model);
        assertEquals(pane.getViewPosition(), position);
        assertTrue(pane.getSelectedVisual() instanceof TransitionVisual);
        // Behind the end of the transition
        panel.selectAt(text.indexOf("</state>"));
        assertSame(pane.getSelectedVisual(), findVisual("a1"));
        panel.selectAt(text.indexOf("event=\"y"));
        assertSame(pane.getSelectedVisual(), getRows().getFirst());
        // Not part of a state: the shown diagram is not changed.
        panel.selectAt(text.indexOf("<datamodel"));
        assertNull(pane.getSelectedVisual());
        assertEquals(panel.getLevel(), document.getState("a"));
        panel.selectAt(text.indexOf("id=\"b\"/"));
        assertEquals(panel.getLevel(), document.getRoot());
        assertSame(pane.getSelectedVisual(), findVisual("b"));
        // Otherwise the cursor would jump to the start of the element.
        assertEquals(selectedRanges, List.of());
    }

    @Test
    public void levelIsOpened() throws Exception {
        document = new ScxmlDocument("<scxml><state id='a'><state id='a1'><state id='a2'/></state></state><state id='b'/></scxml>");
        panel.setDocument(document);
        selectedRanges.clear();
        panel.openLevel("a1");
        assertEquals(panel.getLevel(), document.getState("a1"));
        assertNull(pane.getSelectedVisual());
        assertEquals(selectedRanges, List.of());
        // Without inner states or unknown
        panel.openLevel("b");
        panel.openLevel("c");
        assertEquals(panel.getLevel(), document.getState("a1"));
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
     * Shows a document and gets its transition with the event.
     */
    private TransitionVisual showTransition(String event, String content) throws Exception {
        document = new ScxmlDocument("<scxml>" + content + "</scxml>");
        panel.setDocument(document);
        paint();
        return getTransition(event);
    }

    private TransitionVisual getTransition(String event) {
        return pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual t && t.getTransition() != null
                        && t.getTransition().getData().events().contains(event))
                .map(TransitionVisual.class::cast).findFirst().orElseThrow();
    }

    private static List<Point2D.Float> getPoints(TransitionVisual transition) {
        return transition.getControlPoints().stream().map(Visual::getAbsolutePosition).toList();
    }

    private static Point2D.Float move(Point2D.Float point, float x, float y) {
        return new Point2D.Float(point.x + x, point.y + y);
    }

    private void click(String menuItem, Point2D.Float position) {
        for (Component item : panel.createPopup(position).getComponents()) {
            if (item instanceof JMenuItem entry && menuItem.equals(entry.getText())) {
                entry.doClick();
                paint();
                return;
            }
        }
        throw new AssertionError("No menu item " + menuItem);
    }

    private static final String AROUND_B = """
            <state id="a"><transition event="next" target="b"/></state>
            <state id="b"><transition event="next2" target="c"/></state>
            <state id="c"><transition event="back" target="a"/></state>""";

    @Test
    public void calculatedPointsAreEdited() throws Exception {
        TransitionVisual back = showTransition("back", AROUND_B);
        List<Point2D.Float> points = getPoints(back);
        assertEquals(points.size(), 2);
        assertFalse(back.hasStoredPath());

        // They can only be moved if they are visible. The first click selects the transition.
        Point2D.Float first = points.getFirst();
        send(MouseEvent.MOUSE_PRESSED, first.x, first.y, 1);
        send(MouseEvent.MOUSE_RELEASED, first.x, first.y, 1);
        assertSame(pane.getSelectedVisual(), back);
        assertFalse(document.isModified());
        // A click on the point changes nothing
        drag(first.x, first.y, first.x, first.y);
        assertFalse(document.isModified());

        // All points are stored
        drag(first.x, first.y, first.x + 10, first.y + 30);
        assertEquals(changes, 1);
        back = getTransition("back");
        assertTrue(back.hasStoredPath());
        assertEquals(back.getTransition().getControlPoints(), List.of(move(first, 10, 30), points.getLast()));
        assertSame(pane.getSelectedVisual(), back);
        assertNull(document.getState("a").getPosition());

        // The other one is still visible
        drag(points.getLast().x, points.getLast().y, points.getLast().x, points.getLast().y + 30);
        assertEquals(getPoints(getTransition("back")), List.of(move(first, 10, 30), move(points.getLast(), 0, 30)));

        click("Use Automatic Path", first);
        assertFalse(document.getText().contains("path-control-pos"), document.getText());
        assertEquals(getPoints(getTransition("back")), points);
    }

    @Test
    public void controlPointIsAdded() throws Exception {
        TransitionVisual back = showTransition("back", AROUND_B);
        List<Point2D.Float> points = getPoints(back);
        pane.setSelectedVisual(back);
        Point2D.Float middle = new Point2D.Float((points.getFirst().x + points.getLast().x) / 2, points.getFirst().y + 20);
        click("Add Control Point", middle);
        assertEquals(getTransition("back").getTransition().getControlPoints(),
                List.of(points.getFirst(), middle, points.getLast()));

        // Without calculated points
        TransitionVisual next = getTransition("next");
        assertTrue(next.getControlPoints().isEmpty());
        pane.setSelectedVisual(next);
        click("Add Control Point", new Point2D.Float(100, 100));
        assertEquals(getTransition("next").getTransition().getControlPoints(), List.of(new Point2D.Float(100, 100)));
    }

    @Test
    public void loopIsEdited() throws Exception {
        TransitionVisual loop = showTransition("loop", "<state id='a'><transition event='loop' target='a'/></state><state id='b'/>");
        List<Point2D.Float> points = getPoints(loop);
        assertEquals(points.size(), 2);
        Point2D.Float source = loop.getSourceConnector().getRelativePosition();
        Point2D.Float target = loop.getTargetConnectors().getFirst().getRelativePosition();

        // A calculated loop follows its state and is not stored
        Rectangle2D.Float a = getBounds("a");
        drag(a.getCenterX(), a.getCenterY(), a.getCenterX() + 20, a.getCenterY() + 10);
        loop = getTransition("loop");
        assertTrue(loop.getTransition().getControlPoints().isEmpty());
        assertEquals(getPoints(loop), points.stream().map(point -> move(point, 20, 10)).toList());

        // The ends stay where they are if a point is moved
        pane.setSelectedVisual(loop);
        points = getPoints(loop);
        drag(points.getFirst().x, points.getFirst().y, points.getFirst().x + 30, points.getFirst().y);
        loop = getTransition("loop");
        points = List.of(move(points.getFirst(), 30, 0), points.getLast());
        assertEquals(loop.getTransition().getControlPoints(), points);
        assertEquals(loop.getSourceConnector().getRelativePosition(), source);
        assertEquals(loop.getTargetConnectors().getFirst().getRelativePosition(), target);

        // The stored loop also follows its state
        a = getBounds("a");
        drag(a.getCenterX(), a.getCenterY(), a.getCenterX() + 20, a.getCenterY() + 10);
        assertEquals(getTransition("loop").getTransition().getControlPoints(),
                points.stream().map(point -> move(point, 20, 10)).toList());
    }

    @Test
    public void loopWithMovedEndStaysOutside() throws Exception {
        TransitionVisual loop = showTransition("loop", "<state id='a'><transition event='loop' target='a'/></state><state id='b'/>");
        Rectangle2D.Float a = getBounds("a");
        pane.setSelectedVisual(loop);
        Point2D.Float source = new Point2D.Float();
        loop.getSourceConnector().getControlPosition(source);
        drag(source.x, source.y, source.x, a.y + 30);
        loop = getTransition("loop");
        assertNotNull(loop.getTransition().getSourcePosition());
        assertEquals(loop.getControlPoints().size(), 2);
        getPoints(loop).forEach(point -> assertFalse(a.contains(point), point + " " + a));
        assertFalse(loop.containsPoint((float) a.getCenterX(), (float) a.getCenterY()));
    }

    @Test
    public void onlyPointsThatCanBeStoredAreShown() throws Exception {
        TransitionVisual back = showTransition("back", AROUND_B.replace("target=\"a\"", "target=\"a b\""));
        assertNotNull(back.getRoutePointAt(back.getTargetConnectors().getFirst()));
        assertTrue(back.getControlPoints().isEmpty());

        // The start arrow has no element in the file.
        StringBuilder regions = new StringBuilder();
        for (int i = 1; i <= 8; ++i) {
            regions.append("<state id='r%d'><state id='i%d'/></state>".formatted(i, i));
        }
        document = new ScxmlDocument("<scxml><parallel id='p'>" + regions + "</parallel></scxml>");
        panel.setDocument(document);
        pane.enter(findVisual("p"));
        assertTrue(pane.getModel().getVisuals().stream().noneMatch(visual ->
                visual instanceof TransitionVisual transition && !transition.getControlPoints().isEmpty()));
    }

    private JViewport showInWindow(int width, int height) {
        JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, pane);
        scrollPane.setSize(width, height);
        layoutWindow();
        return scrollPane.getViewport();
    }

    /**
     * Swing does this after each change of the size, it must not move the diagram.
     */
    private void layoutWindow() {
        JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, pane);
        // The scroll bars change the available space
        for (int i = 0; i < 2; ++i) {
            scrollPane.doLayout();
            scrollPane.getViewport().doLayout();
        }
    }

    /**
     * Sends an event at a position of the window.
     */
    private void sendToWindow(int type, Point position) {
        Point point = SwingUtilities.convertPoint(pane.getParent(), position, pane);
        send(type, point.x, point.y, 1);
        layoutWindow();
    }

    /**
     * Gets the position of the diagram in the window.
     */
    private Point getOrigin() {
        Point origin = pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation();
        return SwingUtilities.convertPoint(pane, origin, pane.getParent());
    }

    /**
     * Drags in several steps and checks that the diagram follows the mouse with each of them.
     */
    private void dragDiagram(Point start, int x, int y) {
        Point origin = getOrigin();
        sendToWindow(MouseEvent.MOUSE_PRESSED, start);
        for (int i = 1; i <= 5; ++i) {
            sendToWindow(MouseEvent.MOUSE_DRAGGED, new Point(start.x + x * i / 5, start.y + y * i / 5));
            assertEquals(getOrigin(), new Point(origin.x + x * i / 5, origin.y + y * i / 5));
            assertEquals(pane.getCursor().getType(), Cursor.HAND_CURSOR);
        }
        sendToWindow(MouseEvent.MOUSE_RELEASED, new Point(start.x + x, start.y + y));
        assertEquals(getOrigin(), new Point(origin.x + x, origin.y + y));
        assertEquals(pane.getCursor().getType(), Cursor.DEFAULT_CURSOR);
    }

    @Test
    public void diagramFollowsTheMouse() {
        for (int[] size : new int[][]{{900, 700}, {250, 200}}) {
            showInWindow(size[0], size[1]);
            panel.resetZoom();
            layoutWindow();
            // A position without visuals
            Point free = new Point(size[0] - 25, 3);
            Point origin = getOrigin();
            dragDiagram(free, -20, 30);
            dragDiagram(free, -20, -45);
            dragDiagram(new Point(3, 3), 60, 40);
            dragDiagram(free, -20, -25);
            assertEquals(getOrigin(), origin);
        }
        assertFalse(document.isModified());
        assertEquals(changes, 0);
    }

    @Test
    public void movedDiagramStaysVisible() {
        JViewport viewport = showInWindow(400, 300);
        for (int[] direction : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {1, 1}, {-1, -1}}) {
            Point start = new Point(390, 3);
            sendToWindow(MouseEvent.MOUSE_PRESSED, start);
            Point end = new Point(start.x + direction[0] * 5000, start.y + direction[1] * 5000);
            sendToWindow(MouseEvent.MOUSE_DRAGGED, end);
            Rectangle visible = viewport.getViewRect()
                    .intersection(pane.toComponentCoordinates(pane.getModel().getBounds2D(ImageUtil.createMeasureGraphics())));
            assertTrue(visible.width >= 25 && visible.height >= 25, visible.toString());
            // It follows again as soon as the mouse is back
            sendToWindow(MouseEvent.MOUSE_DRAGGED, start);
            assertEquals(getOrigin(), new Point());
            sendToWindow(MouseEvent.MOUSE_RELEASED, start);
        }
    }

    @Test
    public void statesCanBeMovedInMovedDiagram() {
        showInWindow(900, 700);
        Point2D.Float position = findVisual("a").getAbsolutePosition();
        dragDiagram(new Point(880, 3), -20, 35);
        Point origin = getOrigin();
        Rectangle a = pane.toComponentCoordinates(getBounds("a"));
        drag(a.getCenterX(), a.getCenterY(), a.getCenterX() + 30, a.getCenterY() + 40);
        layoutWindow();
        assertEquals(document.getState("a").getPosition().position(), new Point2D.Float(position.x + 30, position.y + 40));
        // The diagram was created again
        assertEquals(getOrigin(), origin);
        panel.refresh();
        layoutWindow();
        assertEquals(getOrigin(), origin);
    }

    @Test
    public void diagramIsMovedBack() {
        showInWindow(900, 700);
        Point origin = getOrigin();
        for (Runnable action : List.<Runnable>of(panel::fitToWindow, panel::resetZoom, () -> panel.setDocument(document))) {
            dragDiagram(new Point(880, 3), -30, 35);
            action.run();
            layoutWindow();
            assertEquals(getOrigin(), origin);
            assertCentered();
        }
    }

    @Test
    public void movedDiagramIsVisibleInSmallWindow() throws Exception {
        showInWindow(900, 700);
        dragDiagram(new Point(880, 3), 300, 300);
        Point origin = getOrigin();
        showInWindow(880, 690);
        SwingUtilities.invokeAndWait(this::layoutWindow);
        assertEquals(getOrigin(), origin);
        JViewport viewport = showInWindow(400, 300);
        SwingUtilities.invokeAndWait(this::layoutWindow);
        assertTrue(getOrigin().x < viewport.getWidth() - 25 && getOrigin().y < viewport.getHeight() - 25, getOrigin().toString());
    }

    @Test
    public void storedStartAtTheBorderIsNoReasonToMove() throws Exception {
        document = new ScxmlDocument("""
                <scxml xmlns:md="http://berndwengenroth.de/GraphExtension/1.0" md:start-pos="3 60 -2 55 10 10">
                    <state id="a" md:pos="50 20 50 20 50 80"/>
                    <state id="b" md:pos="150 20 150 20 50 80"/>
                </scxml>""");
        panel.setDocument(document);
        paint();
        drag(170, 70, 190, 90);
        assertEquals(getBounds("a").x, 50f);
        assertEquals(getBounds("b").x, 170f);
        drag(190, 90, 10, 90);
        assertEquals(getBounds("b").x, 10f);
        assertEquals(getBounds("a").x, 70f);
    }

    /**
     * Checks that the space at opposite sides of the diagram is equal.
     */
    private void assertCentered() {
        JViewport viewport = (JViewport) pane.getParent();
        Rectangle2D bounds = null;
        for (Visual visual : pane.getModel().getVisuals()) {
            Rectangle2D area = visual.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics());
            bounds = bounds == null ? area : bounds.createUnion(area);
        }
        float scale = pane.getGraphConfiguration()._scale;
        assertEquals(getOrigin().x + bounds.getCenterX() * scale, viewport.getWidth() / 2., 1);
        assertEquals(getOrigin().y + bounds.getCenterY() * scale, viewport.getHeight() / 2., 1);
        assertEquals(viewport.getViewPosition(), new Point());
        assertEquals(pane.getSize(), viewport.getExtentSize());
    }

    @Test
    public void smallDiagramIsCentered() throws Exception {
        showInWindow(900, 700);
        assertCentered();
        showInWindow(1100, 600);
        assertCentered();
        panel.zoom(-3);
        layoutWindow();
        assertCentered();
        panel.resetZoom();
        layoutWindow();
        assertCentered();

        // Not enough space
        showInWindow(300, 700);
        assertEquals(getOrigin(), new Point());
        showInWindow(900, 700);
        assertCentered();

        // It stays where it is if something is added
        Point origin = getOrigin();
        document.addState(document.getRoot(), "c", StateType.STATE, null, DiagramLayout.EMPTY);
        panel.refresh();
        layoutWindow();
        assertEquals(getOrigin(), origin);
        showInWindow(1000, 800);
        assertEquals(getOrigin(), origin);

        // A new document has no position yet
        document = new ScxmlDocument("<scxml/>");
        panel.setDocument(document);
        layoutWindow();
        panel.addState(document.getRoot(), "first", StateType.STATE, null);
        panel.refresh();
        layoutWindow();
        assertCentered();
    }

    @Test
    public void positionOfEachLevelIsRemembered() throws Exception {
        showInWindow(900, 700);
        dragDiagram(new Point(880, 3), -30, 35);
        Point outer = getOrigin();
        Rectangle a = pane.toComponentCoordinates(getBounds("a"));
        // The inner states are in the lower part
        doubleClick(a.getCenterX(), a.getMaxY() - 10);
        layoutWindow();
        assertSame(panel.getLevel(), document.getState("a"));
        assertCentered();
        dragDiagram(new Point(880, 3), -300, 100);
        Point inner = getOrigin();

        panel.showState("a");
        layoutWindow();
        assertSame(panel.getLevel(), document.getRoot());
        assertEquals(getOrigin(), outer);
        panel.showState("a1");
        layoutWindow();
        assertEquals(getOrigin(), inner);

        // Forgotten only for this level
        panel.fitToWindow();
        panel.showState("a");
        panel.showState("a1");
        layoutWindow();
        assertCentered();
        panel.showState("a");
        layoutWindow();
        assertEquals(getOrigin(), outer);

        // Also the scrolled position of large diagrams
        JViewport viewport = showInWindow(150, 100);
        panel.fitToWindow();
        panel.resetZoom();
        layoutWindow();
        viewport.setViewPosition(new Point(40, 30));
        panel.showState("a1");
        layoutWindow();
        Container breadcrumbs = (Container) ((BorderLayout) panel.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        ((JButton) breadcrumbs.getComponent(0)).doClick();
        layoutWindow();
        assertSame(panel.getLevel(), document.getRoot());
        assertEquals(viewport.getViewPosition(), new Point(40, 30));
        assertFalse(document.isModified());

        panel.setDocument(document);
        showInWindow(900, 700);
        assertCentered();
    }

    /**
     * Gets the positions of all states in the window.
     */
    private Map<String, Point> getPositions() {
        layoutWindow();
        paint();
        Map<String, Point> positions = new TreeMap<>();
        for (StateNode state : panel.getLevel().getChildren()) {
            Rectangle bounds = pane.toComponentCoordinates(getBounds(state.getId()));
            positions.put(state.getId(), SwingUtilities.convertPoint(pane, bounds.getLocation(), pane.getParent()));
        }
        return positions;
    }

    private void assertNothingIsBeyondOrigin() {
        for (StateNode state : panel.getLevel().getChildren()) {
            Point2D.Float position = state.getPosition().position();
            assertTrue(position.x >= 0 && position.y >= 0, position.toString());
        }
    }

    @Test
    public void stateIsDraggedBeyondTheOrigin() throws Exception {
        for (int steps : new int[]{0, 5}) {
            TransitionVisual back = showTransition("back", AROUND_B);
            showInWindow(1500, 1000);
            panel.zoom(steps);
            document.setControlPoints(back.getTransition(), back.getPathPoints());
            panel.refresh();
            float scale = pane.getGraphConfiguration()._scale;
            Map<String, Point> before = getPositions();
            String original = document.getText();
            List<Point2D.Float> points = getPoints(getTransition("back"));
            Point2D.Float b = findVisual("b").getAbsolutePosition();

            Point grip = SwingUtilities.convertPoint(pane.getParent(), before.get("a"), pane);
            grip.translate(20, 10);
            drag(grip.x, grip.y, grip.x - 200, grip.y - 250);
            assertNothingIsBeyondOrigin();
            Map<String, Point> after = getPositions();
            assertPosition(after.get("a"), move(before.get("a"), -200, -250));
            assertPosition(after.get("b"), before.get("b"));
            assertPosition(after.get("c"), before.get("c"));
            // The points are moved together with the states
            Point2D.Float newB = findVisual("b").getAbsolutePosition();
            assertTrue(newB.x > b.x && newB.y > b.y);
            List<Point2D.Float> newPoints = getPoints(getTransition("back"));
            for (int i = 0; i < points.size(); ++i) {
                assertEquals(newPoints.get(i).x - points.get(i).x, newB.x - b.x, 0.01);
                assertEquals(newPoints.get(i).y - points.get(i).y, newB.y - b.y, 0.01);
            }

            // One step
            String moved = document.getText();
            document.undo();
            assertEquals(document.getText(), original);
            panel.refresh();
            before.forEach((id, position) -> assertPosition(getPositions().get(id), position));
            document.redo();
            assertEquals(document.getText(), moved);
            // The IDE replaces the document
            panel.updateDocument(new ScxmlDocument(moved));
            after.forEach((id, position) -> assertPosition(getPositions().get(id), position));
        }
    }

    private static Point move(Point point, int x, int y) {
        return new Point(point.x + x, point.y + y);
    }

    /**
     * Compares positions on the screen, they are possibly rounded.
     */
    private static void assertPosition(Point actual, Point expected) {
        assertTrue(actual.distance(expected) < 2.5, actual + " " + expected);
    }

    @Test
    public void statesArePastedBeyondTheOrigin() {
        showInWindow(900, 700);
        panel.setClipboard(new Clipboard("test"));
        pane.setSelectedVisual(findVisual("b"));
        panel.copy();
        pane.setSelectedVisual(null);
        Map<String, Point> before = getPositions();
        click("Paste", new Point2D.Float(-100, -50));
        assertNothingIsBeyondOrigin();
        Map<String, Point> after = getPositions();
        assertPosition(after.get("a"), before.get("a"));
        assertPosition(after.get("b"), before.get("b"));
        assertEquals(after.size(), 3);
        document.undo();
        assertEquals(document.getText(), TEXT);
    }

    @Test
    public void includedStatesKeepTheOrigin() throws Exception {
        Path folder = Files.createTempDirectory("include");
        Path file = folder.resolve("part.xml");
        try {
            Files.writeString(file, "<state id='i'/>");
            document = new ScxmlDocument("""
                    <scxml><state id="a"/><include href="part.xml" parse="text"/></scxml>""", folder.resolve("main.scxml"));
            panel.setDocument(document);
            showInWindow(900, 700);
            Rectangle a = pane.toComponentCoordinates(getBounds("a"));
            Point2D.Float i = findVisual("i").getAbsolutePosition();
            drag(a.getCenterX(), a.getCenterY(), a.getCenterX() - 300, a.getCenterY());
            assertEquals(getBounds("a").x, 0, 2);
            assertEquals(findVisual("i").getAbsolutePosition(), i);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(folder);
        }
    }

    @Test
    public void movedDiagramIsZoomedAtTheMouse() {
        showInWindow(900, 700);
        dragDiagram(new Point(880, 3), -30, 35);
        Point mouse = new Point(200, 150);
        Point point = SwingUtilities.convertPoint(pane.getParent(), mouse, pane);
        Point2D.Float before = pane.toModelCoordinates(point.x, point.y);
        pane.dispatchEvent(new MouseWheelEvent(pane, MouseEvent.MOUSE_WHEEL, 0, InputEvent.CTRL_DOWN_MASK, point.x, point.y, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, -2));
        layoutWindow();
        assertEquals(pane.getGraphConfiguration()._scale, 1.2f);
        point = SwingUtilities.convertPoint(pane.getParent(), mouse, pane);
        Point2D.Float after = pane.toModelCoordinates(point.x, point.y);
        assertEquals(after.x, before.x, 1);
        assertEquals(after.y, before.y, 1);
    }

    @Test
    public void startIsNotAtTheBorder() {
        for (String level : List.of("", "a")) {
            if (!level.isEmpty()) {
                pane.enter(findVisual(level));
            }
            // Including the circle that is shown if it is selected
            Rectangle2D.Float start = getStart().getAbsoluteBounds2D(ImageUtil.createMeasureGraphics());
            assertTrue(start.x > 0 && start.y > 0, start.toString());
            assertTrue(start.getMaxX() < getBounds(level.isEmpty() ? "a" : "a1").x, start.toString());
        }
    }

    @Test
    public void startArrowsPassNoStates() throws Exception {
        // Eight regions need three columns.
        StringBuilder regions = new StringBuilder();
        for (int i = 1; i <= 8; ++i) {
            regions.append("<state id='r%d'><state id='i%d'/><transition event='e' cond='x'/></state>".formatted(i, i));
        }
        for (String text : List.of("<parallel id='p'>" + regions + "</parallel>",
                "<state id='p' initial='a'><history id='h'><transition target='a'/></history>"
                        + "<state id='a'><transition event='e' target='b'/></state><state id='b'/></state>",
                "<state id='p'><initial><transition target='a c'/></initial><state id='a'><transition event='e' target='b'/></state>"
                        + "<state id='b'><transition event='e' target='c'/></state><state id='c'/></state>")) {
            document = new ScxmlDocument("<scxml>" + text + "</scxml>");
            panel.setDocument(document);
            pane.enter(findVisual("p"));
            paint();
            assertStartArrowsPassNoStates();

            // Now, all positions are stored.
            Rectangle2D.Float last = getBounds(document.getState("p").getChildren().getLast().getId());
            drag(last.getCenterX(), last.y + 10, last.getCenterX() + 30, last.y + 20);
            assertNotNull(document.getState("p").getChildren().getFirst().getPosition());
            paint();
            assertStartArrowsPassNoStates();
        }
    }

    private void assertStartArrowsPassNoStates() {
        TransitionVisual start = pane.getModel().getVisuals().stream()
                .filter(visual -> visual instanceof TransitionVisual transition && transition.getSourceVisual() instanceof StartVisual)
                .map(TransitionVisual.class::cast).findFirst().orElseThrow();
        for (StateNode state : document.getState("p").getChildren()) {
            Rectangle2D.Float bounds = getBounds(state.getId());
            // The arrows end at the border.
            for (float x = bounds.x + 10; x < bounds.getMaxX() - 5; x += 5) {
                for (float y = bounds.y + 5; y < bounds.getMaxY() - 5; y += 5) {
                    assertFalse(start.containsPoint(x, y), "Passes " + state.getId());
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
