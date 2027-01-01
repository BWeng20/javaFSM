package com.bw.fsm.ui;

import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.awt.Color;

public class StatusLabelTest {

    private static double getLuminance(Color color) {
        double[] parts = new double[3];
        float[] rgb = color.getRGBColorComponents(null);
        for (int i = 0; i < 3; ++i) {
            parts[i] = rgb[i] <= 0.03928 ? rgb[i] / 12.92 : Math.pow((rgb[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
    }

    /**
     * The minimal contrast for texts as defined by the WCAG of the W3C is 4.5.
     */
    @Test
    public void colorsAreReadable() {
        // Light and dark themes of FlatLaf and of the IDEs
        for (int background : new int[]{0xffffff, 0xf7f8fa, 0xf2f2f2, 0x2b2d30, 0x3c3f41, 0x000000}) {
            for (StatusLabel.Status status : StatusLabel.Status.values()) {
                StatusLabel label = new StatusLabel("x", status);
                label.setBackground(new Color(background));
                double first = getLuminance(label.getForeground()) + 0.05;
                double second = getLuminance(label.getBackground()) + 0.05;
                double contrast = Math.max(first, second) / Math.min(first, second);
                assertTrue(contrast >= 4.5, status + " on " + Integer.toHexString(background) + ": " + contrast);
            }
        }
    }

    @Test
    public void colorDependsOnStatusAndBackground() {
        StatusLabel label = new StatusLabel("x", StatusLabel.Status.ERROR);
        label.setBackground(Color.WHITE);
        Color error = label.getForeground();
        label.setStatus(StatusLabel.Status.OK, "y");
        Color ok = label.getForeground();
        assertNotEquals(ok, error);
        // The theme was changed.
        label.setBackground(Color.BLACK);
        assertNotEquals(label.getForeground(), ok);
    }
}
