package com.bw.fsm.ui;

import org.testng.annotations.Test;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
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
            for (String text : List.of("Connect", "Wait for a browser", "Upload...", "Start", "Restart", "Stop", "Pause", "Step",
                    "Cancel Session", "Send", "Evaluate")) {
                AbstractButton button = find(panel, AbstractButton.class).stream().filter(b -> text.equals(b.getText()))
                        .findFirst().orElseThrow();
                assertVisible(panel, button, text);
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
