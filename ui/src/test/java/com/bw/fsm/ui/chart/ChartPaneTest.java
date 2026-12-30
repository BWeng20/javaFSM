package com.bw.fsm.ui.chart;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.graph.util.ImageUtil;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import javax.swing.JScrollPane;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

public class ChartPaneTest {

    private static final int ACTIVE_LINE = new Color(0x1a7f37).getRGB();

    private static final StateChart CHART = new StateChart(List.of(
            new ChartState("on", ChartState.Kind.STATE, List.of(
                    new ChartState("red", ChartState.Kind.STATE, List.of()),
                    new ChartState("green", ChartState.Kind.STATE, List.of()),
                    new ChartState("last", ChartState.Kind.HISTORY, List.of()))),
            new ChartState("both", ChartState.Kind.PARALLEL, List.of(
                    new ChartState("a", ChartState.Kind.STATE, List.of()),
                    new ChartState("b", ChartState.Kind.STATE, List.of()))),
            new ChartState("off", ChartState.Kind.FINAL, List.of())),
            List.of(new ChartTransition("red[0]", "red", "green"), new ChartTransition("green[0]", "green", "red"),
                    new ChartTransition("on[0]", "on", "both"), new ChartTransition("both[0]", "both", "off"),
                    new ChartTransition("a[0]", "a", "a")));

    private ChartPane pane;

    @BeforeMethod
    public void createPane() {
        pane = new ChartPane();
        pane.setFont(new Font(Font.DIALOG, Font.PLAIN, 12));
        pane.setForeground(Color.BLACK);
        pane.setBackground(Color.WHITE);
        pane.setChart(CHART);
    }

    private BufferedImage paint() {
        Dimension size = pane.getPreferredSize();
        pane.setSize(size);
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = image.createGraphics();
        pane.paint(g2);
        g2.dispose();
        return image;
    }

    private static long count(BufferedImage image, int rgb) {
        int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
        return Arrays.stream(pixels).filter(pixel -> pixel == rgb).count();
    }

    private Rectangle2D.Float getBounds(String name) {
        return pane.getModel().getVisuals().stream()
                .filter(visual -> visual.getId() instanceof ChartState state && state.name().equals(name))
                .findFirst().orElseThrow().getAbsoluteBounds2D(ImageUtil.createMeasureGraphics());
    }

    @Test
    public void innerStatesAreInsideOfTheirParents() {
        assertTrue(getBounds("on").contains(getBounds("red")));
        assertTrue(getBounds("on").contains(getBounds("green")));
        assertTrue(getBounds("both").contains(getBounds("a")));
        assertFalse(getBounds("on").intersects(getBounds("both")));
        assertFalse(getBounds("red").intersects(getBounds("green")));
    }

    @Test
    public void onlyActiveElementsAreHighlighted() {
        assertEquals(count(paint(), ACTIVE_LINE), 0);
        pane.setActive(List.of("on", "red", "unknown"), List.of());
        long states = count(paint(), ACTIVE_LINE);
        assertTrue(states > 0);
        pane.setActive(List.of("on", "red"), List.of("green[0]"));
        assertTrue(count(paint(), ACTIVE_LINE) > states);
        pane.setActive(List.of(), List.of());
        assertEquals(count(paint(), ACTIVE_LINE), 0);
    }

    @Test
    public void activeColorCanBeChanged() {
        pane.setActive(List.of("on", "red"), List.of("green[0]"));
        long defaultPixels = count(paint(), ACTIVE_LINE);
        pane.setActiveColor(Color.MAGENTA);
        assertEquals(count(paint(), ACTIVE_LINE), 0);
        assertEquals(count(paint(), Color.MAGENTA.getRGB()), defaultPixels);
        pane.setActiveColor(null);
        assertEquals(count(paint(), ACTIVE_LINE), defaultPixels);
    }

    @Test
    public void colorsCanBeChanged() {
        assertTrue(count(paint(), Color.BLACK.getRGB()) > 0);
        pane.setForeground(Color.YELLOW);
        pane.setBackground(Color.BLUE);
        pane.refresh();
        BufferedImage image = paint();
        assertEquals(count(image, Color.BLACK.getRGB()), 0);
        assertEquals(count(image, Color.WHITE.getRGB()), 0);
        assertTrue(count(image, Color.YELLOW.getRGB()) > 0);
    }

    @Test
    public void initialStatesAreMarked() {
        BufferedImage image = paint();
        assertTrue(hasStart(image, "on"));
        assertTrue(hasStart(image, "red"));
        assertFalse(hasStart(image, "green"));
        // All states of a parallel state are entered.
        assertFalse(hasStart(image, "a"));
        assertFalse(hasStart(image, "b"));
    }

    private boolean hasStart(BufferedImage image, String name) {
        Rectangle2D.Float bounds = getBounds(name);
        return image.getRGB((int) bounds.x - 15, (int) bounds.getCenterY()) == Color.BLACK.getRGB();
    }

    @Test
    public void statesCanNotBeMoved() {
        Rectangle2D.Float bounds = getBounds("red");
        int x = (int) bounds.getCenterX();
        int y = (int) bounds.getCenterY();
        assertNull(pane.getVisualAt(x, y));
        pane.dispatchEvent(new MouseEvent(pane, MouseEvent.MOUSE_MOVED, 0, 0, x, y, 0, false));
        assertEquals(getBounds("red"), bounds);
        assertNull(pane.getSelectedVisual());
    }

    @Test
    public void wheelScrollsWithoutCtrl() {
        JScrollPane scrollPane = new JScrollPane(pane);
        scrollPane.setSize(80, 80);
        scrollPane.doLayout();
        scrollPane.getViewport().doLayout();
        sendWheel(0);
        assertNotEquals(scrollPane.getViewport().getViewPosition(), new Point());
        assertEquals(pane.getGraphConfiguration()._scale, 1f);
        sendWheel(InputEvent.CTRL_DOWN_MASK);
        assertTrue(pane.getGraphConfiguration()._scale < 1);
    }

    private void sendWheel(int modifiers) {
        pane.dispatchEvent(new MouseWheelEvent(pane, MouseEvent.MOUSE_WHEEL, 0, modifiers, 10, 10, 0, false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 1));
    }

    @Test
    public void emptyAndWrongChartsAreHandled() {
        pane.setChart(null);
        assertTrue(pane.getModel().getVisuals().isEmpty());
        pane.setChart(new StateChart(List.of(), List.of()));
        paint();
        StateChart wrong = new StateChart(List.of(), List.of(new ChartTransition("a[0]", "a", "b")));
        expectThrows(IllegalArgumentException.class, () -> pane.setChart(wrong));
    }
}
