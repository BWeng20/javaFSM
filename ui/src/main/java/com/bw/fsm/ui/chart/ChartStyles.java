package com.bw.fsm.ui.chart;

import com.bw.graph.DrawStyle;
import com.bw.graph.SimpleDrawStyle;
import com.bw.graph.util.ImageUtil;

import org.jetbrains.annotations.NotNull;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/**
 * The styles for states and transitions that are either all active or all not active.
 *
 * @param parent     States with children.
 * @param state      States without children.
 * @param parallel   Parallel states.
 * @param transition Transitions.
 */
record ChartStyles(@NotNull DrawStyle parent, @NotNull DrawStyle state, @NotNull DrawStyle parallel,
                   @NotNull DrawStyle transition) {

    private static final Color ACTIVE_ON_DARK = new Color(0x5fd47e);
    private static final Color ACTIVE_ON_LIGHT = new Color(0x1a7f37);

    static @NotNull ChartStyles createNormal(@NotNull Font font, @NotNull Color foreground, @NotNull Color background) {
        return create(font, foreground, foreground, background, background, 1.2f);
    }

    static @NotNull ChartStyles createActive(@NotNull Font font, @NotNull Color foreground, @NotNull Color background) {
        boolean isDark = getBrightness(background) < getBrightness(foreground);
        Color line = isDark ? ACTIVE_ON_DARK : ACTIVE_ON_LIGHT;
        return create(font, foreground, line, background, mix(line, background), 2.5f);
    }

    private static int getBrightness(@NotNull Color color) {
        return color.getRed() + color.getGreen() + color.getBlue();
    }

    private static @NotNull Color mix(@NotNull Color color, @NotNull Color background) {
        return new Color((color.getRed() + 2 * background.getRed()) / 3,
                (color.getGreen() + 2 * background.getGreen()) / 3,
                (color.getBlue() + 2 * background.getBlue()) / 3);
    }

    private static @NotNull ChartStyles create(@NotNull Font font, @NotNull Color text, @NotNull Color line,
                                               @NotNull Color background, @NotNull Color fill, float width) {
        BasicStroke stroke = new BasicStroke(width);
        BasicStroke dashed = new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10,
                new float[]{7, 4}, 0);
        return new ChartStyles(createStyle(font, text, line, background, stroke),
                createStyle(font, text, line, fill, stroke),
                createStyle(font, text, line, background, dashed),
                createStyle(font, text, line, background, stroke));
    }

    private static @NotNull DrawStyle createStyle(@NotNull Font font, @NotNull Color text, @NotNull Color line,
                                                  @NotNull Color fill, @NotNull BasicStroke stroke) {
        SimpleDrawStyle style = new SimpleDrawStyle();
        style._font = font;
        style._fontMetrics = getFontMetrics(font);
        style._textPaint = text;
        style._linePaint = line;
        style._fillPaint = fill;
        style._background = fill;
        style._lineStroke = stroke;
        return style;
    }

    static @NotNull FontMetrics getFontMetrics(@NotNull Font font) {
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        try {
            return g2.getFontMetrics(font);
        } finally {
            g2.dispose();
        }
    }

    @NotNull DrawStyle getStyle(@NotNull ChartState state) {
        if (state.kind() == ChartState.Kind.PARALLEL) {
            return parallel;
        }
        return state.children().isEmpty() ? state() : parent;
    }
}
