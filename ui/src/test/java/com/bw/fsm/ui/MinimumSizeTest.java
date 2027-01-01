package com.bw.fsm.ui;

import org.testng.annotations.Test;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class MinimumSizeTest {

    @Test
    public void allButtonsAreVisible() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TraceClient panel = new TraceClient();
            ServerPanel serverPanel = find(panel, ServerPanel.class).getFirst();
            assertFalse(serverPanel.isVisible());
            Dimension size = panel.getMinimumSize();

            // The size contains the space for the panel of the server.
            serverPanel.setVisible(true);
            assertEquals(panel.getMinimumSize(), size);

            layout(panel, size);
            for (String text : List.of("Connect", "Wait for a browser", "Upload...", "Start", "Restart Run", "Stop Run",
                    "Pause", "Step",
                    "Cancel Session", "Send", "Evaluate", "Clear", "Copy")) {
                assertVisible(panel, findButton(panel, text), text);
            }
        });
    }

    @Test
    public void longErrorsDontChangeTheSize() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TraceClient panel = new TraceClient();
            Dimension size = panel.getMinimumSize();
            find(panel, ControlPanel.class).getFirst().showError("A long error message ".repeat(50));
            assertEquals(panel.getMinimumSize(), size);
        });
    }

    /**
     * Below the diagram, beside it and beside it with low height.
     */
    @Test
    public void controlsAreAlignedInAllForms() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Dimension size : List.of(new Dimension(1100, 800), new Dimension(1100, 350), new Dimension(1700, 280))) {
                TraceClient panel = new TraceClient(false);
                find(panel, ServerPanel.class).getFirst().setVisible(true);
                // The first one changes the form.
                layout(panel, size);
                layout(panel, size);
                ControlPanel controls = find(panel, ControlPanel.class).getFirst();
                JComponent event = find(controls, JComboBox.class).getFirst();
                JComponent send = findButton(controls, "Send");
                JComponent evaluate = findButton(controls, "Evaluate");
                assertEquals(send.getX(), evaluate.getX(), size.toString());
                assertEquals(send.getWidth(), evaluate.getWidth(), size.toString());
                assertEquals(event.getY() + event.getHeight() / 2, send.getY() + send.getHeight() / 2, 1, size.toString());
                for (Component child : controls.getComponents()) {
                    if (child instanceof JTextField || child instanceof JComboBox) {
                        assertTrue(child.getWidth() >= 80, size.toString());
                        assertVisible(panel, (JComponent) child, size.toString());
                    }
                }
                assertVisible(panel, evaluate, size.toString());
            }
        });
    }

    private static AbstractButton findButton(Container container, String text) {
        return find(container, AbstractButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
                .orElseThrow();
    }

    /**
     * Checks that no parent cuts off the component.
     */
    private static void assertVisible(Container root, JComponent component, String name) {
        assertTrue(component.getWidth() > 0 && component.getHeight() > 0, name);
        for (Container parent = component.getParent(); ; parent = parent.getParent()) {
            Point pos = SwingUtilities.convertPoint(component, 0, 0, parent);
            assertTrue(pos.x >= 0 && pos.y >= 0 && pos.x + component.getWidth() <= parent.getWidth()
                    && pos.y + component.getHeight() <= parent.getHeight(), name + " is cut off");
            if (parent == root) {
                return;
            }
        }
    }

    private static void layout(Container container, Dimension size) {
        container.setSize(size);
        layout(container);
    }

    private static void layout(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container c) {
                layout(c);
            }
        }
    }

    private static <T> List<T> find(Container container, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : container.getComponents()) {
            if (type.isInstance(child)) {
                result.add(type.cast(child));
            }
            if (child instanceof Container c) {
                result.addAll(find(c, type));
            }
        }
        return result;
    }
}
