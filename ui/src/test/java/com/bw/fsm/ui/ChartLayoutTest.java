package com.bw.fsm.ui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.awt.Dimension;
import java.awt.Rectangle;

import javax.swing.JPanel;

public class ChartLayoutTest {

    private final JPanel chart = new JPanel();
    private final TestControls controls = new TestControls();
    private final JPanel panel = new JPanel(new ChartLayout(chart, controls));

    private static class TestControls extends JPanel implements ChartLayout.Controls {
        private boolean isNarrow;

        @Override
        public void setNarrow(boolean narrow) {
            isNarrow = narrow;
        }

        @Override
        public Dimension getPreferredSize(boolean narrow) {
            return narrow ? new Dimension(300, 180) : new Dimension(400, 150);
        }

        @Override
        public Dimension getPreferredSize() {
            return getPreferredSize(isNarrow);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }
    }

    public ChartLayoutTest() {
        panel.add(chart);
        panel.add(controls);
    }

    private void layout(int width, int height) {
        panel.setSize(width, height);
        panel.doLayout();
    }

    @Test
    public void controlsAreBelowOrBeside() {
        layout(1000, 700);
        assertEquals(chart.getBounds(), new Rectangle(0, 0, 1000, 550));
        assertEquals(controls.getBounds(), new Rectangle(0, 550, 1000, 150));
        assertEquals(panel.getMinimumSize(), new Dimension(400, 250));

        layout(1000, 200);
        assertEquals(chart.getBounds(), new Rectangle(0, 0, 700, 200));
        assertEquals(controls.getBounds(), new Rectangle(700, 0, 300, 200));
        assertEquals(panel.getMinimumSize(), new Dimension(300, 150));

        // Too low for the narrow form
        layout(1000, 160);
        assertEquals(chart.getBounds(), new Rectangle(0, 0, 600, 160));
        assertEquals(controls.getBounds(), new Rectangle(600, 0, 400, 160));
        assertEquals(panel.getMinimumSize(), new Dimension(400, 150));

        // Only the narrow form fits beside the diagram
        layout(550, 200);
        assertEquals(controls.getBounds(), new Rectangle(250, 0, 300, 200));
        assertEquals(panel.getMinimumSize(), new Dimension(300, 180));

        // Not enough space beside the diagram
        layout(499, 200);
        assertEquals(controls.getBounds(), new Rectangle(0, 50, 499, 150));
        assertTrue(chart.getHeight() > 0);
    }
}
