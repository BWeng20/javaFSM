package com.bw.fsm.ui;

import org.jetbrains.annotations.NotNull;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.io.Serial;

/**
 * A row of controls. If there is not enough space, the layout moves the last controls to a second row that is not visible.
 * Therefore, the minimum size contains all controls.
 */
class ControlRow extends JPanel {

    @Serial
    private static final long serialVersionUID = 1L;

    ControlRow() {
        super(new FlowLayout(FlowLayout.LEADING, 5, 5));
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    /**
     * Reserves the space for a second text of a button, so the other controls don't move if the text changes.
     */
    static void reserveSpace(@NotNull JButton button, @NotNull String otherText) {
        Dimension size = button.getPreferredSize();
        size.width = Math.max(size.width, new JButton(otherText).getPreferredSize().width);
        button.setPreferredSize(size);
    }
}
