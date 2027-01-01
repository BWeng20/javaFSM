package com.bw.fsm.ui;

import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;
import javax.swing.JLabel;
import java.awt.Color;
import java.io.Serial;

/**
 * Shows a status in a color that can be read on the current background, also after the theme was changed.
 */
class StatusLabel extends JLabel {

    @Serial
    private static final long serialVersionUID = 1L;

    enum Status {
        OK(0x1a7f37, 0x5fd47e),
        WAITING(0x8a5c00, 0xe3b341),
        ERROR(0xc01c28, 0xff9a92);

        private final Color onLight;
        private final Color onDark;

        Status(int onLight, int onDark) {
            this.onLight = new Color(onLight);
            this.onDark = new Color(onDark);
        }

        @NotNull Color getColor(@NotNull Color background) {
            // The usual weights of the colors for the brightness.
            int brightness = (299 * background.getRed() + 587 * background.getGreen() + 114 * background.getBlue()) / 1000;
            return brightness < 128 ? onDark : onLight;
        }
    }

    private Status status;

    StatusLabel(@NotNull Icon icon, @NotNull Status status) {
        super(icon);
        this.status = status;
    }

    StatusLabel(@NotNull String text, @NotNull Status status) {
        super(text);
        this.status = status;
    }

    void setStatus(@NotNull Status newStatus, @NotNull String text) {
        status = newStatus;
        setText(text);
        repaint();
    }

    @Override
    public Color getForeground() {
        Color background = getBackground();
        // Also called by the super constructor
        return status == null || background == null ? super.getForeground() : status.getColor(background);
    }
}
