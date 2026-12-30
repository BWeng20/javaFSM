package com.bw.fsm.ui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.awt.Dimension;
import java.awt.Rectangle;

import javax.swing.JPanel;

public class ChartLayoutTest {

    private final JPanel chart = new JPanel();
    private final JPanel controls = new JPanel();
    private final JPanel panel = new JPanel(new ChartLayout(chart, controls));

    public ChartLayoutTest() {
        controls.setPreferredSize(new Dimension(400, 150));
        controls.setMinimumSize(new Dimension(400, 150));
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
        assertEquals(chart.getBounds(), new Rectangle(0, 0, 600, 200));
        assertEquals(controls.getBounds(), new Rectangle(600, 0, 400, 200));
        assertEquals(panel.getMinimumSize(), new Dimension(400, 150));

        // Not enough space beside the diagram
        layout(500, 200);
        assertEquals(controls.getBounds(), new Rectangle(0, 50, 500, 150));
        assertTrue(chart.getHeight() > 0);
    }
}
