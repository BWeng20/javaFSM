package com.bw.fsm.ui;

import org.jetbrains.annotations.NotNull;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.Insets;

import javax.swing.JComponent;

/**
 * Common cells for controls that are arranged by a {@link java.awt.GridBagLayout}, so labels and fields of all rows are
 * aligned.
 */
final class FormGrid {

    private static final int GAP = 5;
    private static final int MINIMAL_FIELD_WIDTH = 80;

    private FormGrid() {
    }

    /**
     * @param width  Number of columns.
     * @param weight Zero if the column shall not grow.
     */
    static @NotNull GridBagConstraints cell(int column, int row, int width, double weight) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = column;
        gc.gridy = row;
        gc.gridwidth = width;
        gc.weightx = weight;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(GAP, column == 0 ? GAP : 0, 0, GAP);
        return gc;
    }

    /**
     * Uses all remaining height, so the rows stay at the top.
     */
    static @NotNull GridBagConstraints filler(int row) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.weighty = 1;
        return gc;
    }

    /**
     * Lets fields shrink if there is not enough space for their preferred width.
     */
    static void setShrinkable(@NotNull JComponent... fields) {
        for (JComponent field : fields) {
            Dimension size = field.getPreferredSize();
            field.setMinimumSize(new Dimension(Math.min(size.width, MINIMAL_FIELD_WIDTH), size.height));
        }
    }
}
