package com.bw.fsm.editor.view;

import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.util.ImageUtil;
import com.bw.graph.visual.Visual;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.awt.Point;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

public class FsmViewPanelTest {

    private FsmViewPanel panel;
    private ScxmlDocument document;

    @BeforeMethod
    public void createPanel() throws DocumentException {
        document = new ScxmlDocument("""
                <scxml>
                    <state id="off"><transition event="on" target="p"/><transition event="none"/></state>
                    <parallel id="p">
                        <state id="a"><state id="a1"><transition event="x" target="a2"/></state><state id="a2"/></state>
                        <state id="b"><state id="b1"/></state>
                    </parallel>
                    <state id="c"><state id="c1"/><state id="c2"><state id="c21"/></state></state>
                </scxml>""");
        panel = new FsmViewPanel();
        panel.setFont(new Font(Font.DIALOG, Font.PLAIN, 12));
        panel.setForeground(Color.BLACK);
        panel.setBackground(Color.WHITE);
        panel.setActiveColor(Color.MAGENTA);
        panel.setDocument(document);
    }

    private void setActive(String... ids) {
        panel.setActive(Stream.of(ids).map(document::getState).toList(), List.of());
    }

    private BufferedImage paint() {
        GraphPane pane = panel.getGraphPane();
        Dimension size = pane.getPreferredSize();
        pane.setSize(size);
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = image.createGraphics();
        pane.paint(g2);
        g2.dispose();
        return image;
    }

    private long countActivePixels() {
        BufferedImage image = paint();
        int width = image.getWidth();
        int[] pixels = image.getRGB(0, 0, width, image.getHeight(), null, 0, width);
        return Arrays.stream(pixels).filter(pixel -> pixel == Color.MAGENTA.getRGB()).count();
    }

    @Test
    public void activeElementsAreHighlighted() {
        panel.setFollowActive(false);
        assertEquals(countActivePixels(), 0);
        setActive("off");
        long states = countActivePixels();
        assertTrue(states > 0);
        StateNode off = document.getState("off");
        panel.setActive(List.of(off), List.of(off.getTransitions().getFirst()));
        long withEdge = countActivePixels();
        assertTrue(withEdge > states);
        // Without a target, it is part of the list below the state.
        panel.setActive(List.of(off), off.getTransitions());
        assertTrue(countActivePixels() > withEdge);
        setActive();
        assertEquals(countActivePixels(), 0);
    }

    @Test
    public void activeLevelIsShown() {
        setActive("c", "c1");
        assertSame(panel.getLevel(), document.getState("c"));
        // The level that contains all active states
        setActive("p", "a", "a1", "b", "b1");
        assertSame(panel.getLevel(), document.getState("p"));
        setActive("off");
        assertSame(panel.getLevel(), document.getRoot());
        setActive("c", "c2", "c21");
        assertSame(panel.getLevel(), document.getState("c2"));
        // At the end, the last level is kept.
        setActive("c", "c2");
        setActive("c");
        setActive();
        assertSame(panel.getLevel(), document.getState("c2"));
    }

    /**
     * Sets a size that is too small for the diagram.
     */
    private JViewport setSmallSize() {
        panel.setSize(150, 150);
        layout(panel);
        return (JViewport) panel.getGraphPane().getParent();
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container inner) {
                layout(inner);
            }
        }
    }

    @Test
    public void viewIsStableWhileStatesAreChanged() {
        JViewport viewport = setSmallSize();
        setActive("p", "a", "a2", "b", "b1");
        assertSame(panel.getLevel(), document.getState("p"));
        List<Object> changes = new ArrayList<>();
        viewport.addChangeListener(e -> changes.add(viewport.getViewPosition()));
        GraphPane pane = panel.getGraphPane();
        Object model = pane.getModel();
        // Each state is reported separately.
        setActive("p", "a", "b", "b1");
        setActive("p", "b", "b1");
        setActive("p", "a", "b", "b1");
        assertSame(pane.getModel(), model);
        assertEquals(changes, List.of());
        setActive("p", "a", "a2", "b", "b1");
        assertSame(panel.getLevel(), document.getState("p"));
        assertEquals(changes, List.of());

        setActive("p", "a", "a2");
        assertSame(panel.getLevel(), document.getState("p"));
    }

    @Test(timeOut = 20000)
    public void incompleteStatesAreShownLater() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            setActive("p", "a", "a1", "b", "b1");
            setActive("p", "a", "b", "b1");
        });
        Object model = panel.getGraphPane().getModel();
        while (panel.getGraphPane().getModel() == model) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> assertSame(panel.getLevel(), document.getState("p")));
    }

    @Test
    public void activeStateIsVisible() {
        JViewport viewport = setSmallSize();
        for (boolean follow : new boolean[]{true, false}) {
            panel.setFollowActive(follow);
            StateNode oldLevel = panel.getLevel();
            for (String id : List.of("a1", "a2", "a1")) {
                setActive("p", "a", id, "b", "b1");
                // Both don't fit, so the changed one is visible.
                assertVisible(viewport, id);
            }
            setActive("off");
            if (follow) {
                assertVisible(viewport, "off");
            } else {
                assertSame(panel.getLevel(), oldLevel);
            }
        }
    }

    @Test
    public void movedDiagramShowsActiveStates() {
        JViewport viewport = setSmallSize();
        GraphPane pane = panel.getGraphPane();
        setActive("p", "a", "a1", "b", "b1");
        for (int distance : new int[]{100, -100}) {
            for (int type : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED}) {
                int move = type == MouseEvent.MOUSE_PRESSED ? 0 : distance;
                pane.dispatchEvent(new MouseEvent(pane, type, 0, InputEvent.BUTTON1_DOWN_MASK, 50 + move, 50 + move, 1, false,
                        MouseEvent.BUTTON1));
            }
            layout(panel);
            setActive("p", "a", "a2", "b", "b1");
            assertVisible(viewport, "a2");
            setActive("p", "a", "a1", "b", "b1");
            assertVisible(viewport, "a1");
        }
        // Another level
        setActive("off");
        layout(panel);
        assertVisible(viewport, "off");
        assertEquals(pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation(), new Point());
    }

    @Test
    public void positionOfEachLevelIsRemembered() {
        panel.setSize(900, 700);
        layout(panel);
        GraphPane pane = panel.getGraphPane();
        Point outer = pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation();
        // In the center
        assertTrue(outer.x > 25 && outer.y > 25, outer.toString());
        for (int type : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED}) {
            int move = type == MouseEvent.MOUSE_PRESSED ? 0 : 30;
            pane.dispatchEvent(new MouseEvent(pane, type, 0, InputEvent.BUTTON1_DOWN_MASK, 50 + move, 50 + move, 1, false,
                    MouseEvent.BUTTON1));
        }
        outer.translate(30, 30);
        assertEquals(pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation(), outer);
        setActive("p", "a", "a1", "b", "b1");
        layout(panel);
        assertNotEquals(pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation(), outer);
        setActive("off");
        layout(panel);
        assertEquals(pane.toComponentCoordinates(new Rectangle2D.Float()).getLocation(), outer);
    }

    private void assertVisible(JViewport viewport, String id) {
        Rectangle bounds = panel.getBounds(document.getState(id));
        assertTrue(viewport.getViewRect().contains(bounds), id + " " + bounds + " " + viewport.getViewRect());
    }

    @Test
    public void positionIsKnownBeforeTheSize() throws Exception {
        JViewport viewport = (JViewport) panel.getGraphPane().getParent();
        SwingUtilities.invokeAndWait(() -> {
            panel.setFollowActive(false);
            setActive("c", "c1");
            setSmallSize();
            assertFalse(viewport.getViewRect().contains(panel.getBounds(document.getState("c1"))));
        });
        // The event about the new size is handled before.
        SwingUtilities.invokeAndWait(() -> assertVisible(viewport, "c1"));
    }

    /**
     * Compares the calculated area with the drawn one.
     */
    @Test
    public void boundsOfInnerStatesAreCorrect() {
        panel.setFollowActive(false);
        setActive("p", "a", "a2", "b", "b1");
        for (String level : List.of("p", "")) {
            panel.setDocument(document);
            if (!level.isEmpty()) {
                click(level, 2);
            }
            // Only this state is filled.
            panel.setActive(List.of(document.getState("a2")), List.of());
            Rectangle filled = getFilledArea();
            Rectangle bounds = panel.getBounds(document.getState("a2"));
            assertTrue(bounds.contains(filled), bounds + " " + filled);
            assertEquals(filled.getCenterX(), bounds.getCenterX(), 3);
            assertEquals(filled.getCenterY(), bounds.getCenterY(), 3);
        }
    }

    private Rectangle getFilledArea() {
        int fill = ((Color) FsmStyles.createActive(panel.getFont(), Color.BLACK, Color.WHITE, Color.MAGENTA).leafOutline()
                .getFillPaint()).getRGB();
        BufferedImage image = paint();
        Rectangle area = null;
        for (int y = 0; y < image.getHeight(); ++y) {
            for (int x = 0; x < image.getWidth(); ++x) {
                if (image.getRGB(x, y) == fill) {
                    Rectangle pixel = new Rectangle(x, y, 1, 1);
                    area = area == null ? pixel : area.union(pixel);
                }
            }
        }
        assertNotNull(area);
        return area;
    }

    @Test
    public void selectedLevelIsKept() {
        setActive("off");
        click("p", 1);
        assertSame(panel.getLevel(), document.getRoot());
        click("p", 2);
        assertSame(panel.getLevel(), document.getState("p"));
        assertFalse(panel.isFollowActive());
        setActive("c", "c1");
        assertSame(panel.getLevel(), document.getState("p"));
        panel.setFollowActive(true);
        assertSame(panel.getLevel(), document.getState("c"));
    }

    @Test
    public void nothingCanBeChanged() {
        String text = document.getText();
        Rectangle2D.Float bounds = getBounds("off");
        GraphPane pane = panel.getGraphPane();
        drag(bounds.getCenterX(), bounds.y + 5, 0);
        // Would connect states or select several ones in the editor.
        drag(bounds.getCenterX(), bounds.y + 5, InputEvent.SHIFT_DOWN_MASK);
        drag(bounds.getCenterX(), bounds.y + 5, InputEvent.CTRL_DOWN_MASK);
        assertTrue(pane.getSelectedVisuals().isEmpty());
        click("off", 2);
        assertEquals(pane.getComponentCount(), 0);
        assertSame(panel.getLevel(), document.getRoot());
        assertEquals(getBounds("off"), bounds);
        assertEquals(document.getText(), text);
    }

    private Rectangle2D.Float getBounds(String id) {
        Visual visual = panel.getGraphPane().getModel().getVisuals().stream()
                .filter(v -> v instanceof StateVisual state && id.equals(state.getState().getId())).findFirst()
                .orElseThrow();
        return visual.getAbsoluteBounds2D(ImageUtil.createMeasureGraphics());
    }

    private void click(String id, int count) {
        Rectangle2D.Float bounds = getBounds(id);
        send(MouseEvent.MOUSE_CLICKED, bounds.getCenterX(), bounds.y + 5, count, 0);
    }

    private void send(int event, double x, double y, int count, int modifiers) {
        GraphPane pane = panel.getGraphPane();
        pane.dispatchEvent(new MouseEvent(pane, event, 0, InputEvent.BUTTON1_DOWN_MASK | modifiers, (int) x, (int) y, count,
                false, MouseEvent.BUTTON1));
    }

    private void drag(double x, double y, int modifiers) {
        send(MouseEvent.MOUSE_PRESSED, x, y, 1, modifiers);
        send(MouseEvent.MOUSE_DRAGGED, x + 50, y + 50, 0, modifiers);
        send(MouseEvent.MOUSE_DRAGGED, x + 100, y + 100, 0, modifiers);
        send(MouseEvent.MOUSE_RELEASED, x + 100, y + 100, 1, modifiers);
    }
}
