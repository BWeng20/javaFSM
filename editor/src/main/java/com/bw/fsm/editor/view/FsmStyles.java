package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.DrawStyle;
import com.bw.graph.SimpleDrawStyle;
import com.bw.graph.util.ImageUtil;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/**
 * The styles for all parts of the diagram.
 *
 * @param start        Start nodes.
 * @param stateOutline Outline of states with inner states.
 * @param leafOutline  Outline of states without inner states.
 * @param parallel     Outline of parallel states.
 * @param stateInner   Inner drawings of the states.
 * @param stateFocus   The frame around selected states.
 * @param edge         Transitions.
 * @param background   Color of the background.
 */
public record FsmStyles(@NotNull DrawStyle start, @NotNull DrawStyle stateOutline, @NotNull DrawStyle leafOutline,
                        @NotNull DrawStyle parallel, @NotNull DrawStyle stateInner, @NotNull DrawStyle stateFocus,
                        @NotNull DrawStyle edge, @NotNull Color background) {

    private static final Color ACTIVE_ON_DARK = new Color(0x5fd47e);
    private static final Color ACTIVE_ON_LIGHT = new Color(0x1a7f37);

    /**
     * Creates all styles for two colors.
     */
    public static @NotNull FsmStyles create(@NotNull Font font, @NotNull Color foreground, @NotNull Color background) {
        return create(font, foreground, foreground, background, background, 2, 1);
    }

    /**
     * Creates the styles for active states and transitions.
     *
     * @param activeColor Color of the lines or null for a default that fits to the background.
     */
    public static @NotNull FsmStyles createActive(@NotNull Font font, @NotNull Color foreground,
                                                  @NotNull Color background, @Nullable Color activeColor) {
        boolean isDark = getBrightness(background) < getBrightness(foreground);
        Color defaultColor = isDark ? ACTIVE_ON_DARK : ACTIVE_ON_LIGHT;
        Color line = activeColor == null ? defaultColor : activeColor;
        return create(font, foreground, line, background, mix(line, background), 3, 2.5f);
    }

    private static @NotNull FsmStyles create(@NotNull Font font, @NotNull Color text, @NotNull Color line,
                                             @NotNull Color background, @NotNull Color leafFill, float outlineWidth,
                                             float edgeWidth) {
        BasicStroke outline = new BasicStroke(outlineWidth);
        BasicStroke dashed = new BasicStroke(outlineWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10,
                new float[]{7, 4}, 0);
        BasicStroke focus = new BasicStroke(2.0f, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER, 10.0f,
                new float[]{5}, 0.0f);
        return new FsmStyles(createStyle(font, text, line, line, background, new BasicStroke(1)),
                createStyle(font, text, line, background, background, outline),
                createStyle(font, text, line, leafFill, background, outline),
                createStyle(font, text, line, background, background, dashed),
                createStyle(font, text, line, background, background, new BasicStroke(1)),
                createStyle(font, Color.GRAY, Color.GRAY, background, background, focus),
                createStyle(font, text, line, background, background, new BasicStroke(edgeWidth)), background);
    }

    /**
     * Creates the same styles with another color for lines and texts.
     */
    public @NotNull FsmStyles withForeground(@NotNull Color foreground) {
        return create(edge.getFont(), foreground, background);
    }

    @NotNull DrawStyle getOutline(@NotNull StateInfo state) {
        if (state.kind() == StateNode.Kind.PARALLEL) {
            return parallel;
        }
        return state.hasChildren() ? stateOutline : leafOutline;
    }

    private static int getBrightness(@NotNull Color color) {
        return color.getRed() + color.getGreen() + color.getBlue();
    }

    private static @NotNull Color mix(@NotNull Color color, @NotNull Color background) {
        return new Color((color.getRed() + 2 * background.getRed()) / 3,
                (color.getGreen() + 2 * background.getGreen()) / 3,
                (color.getBlue() + 2 * background.getBlue()) / 3);
    }

    private static @NotNull DrawStyle createStyle(@NotNull Font font, @NotNull Color text, @NotNull Color line,
                                                  @NotNull Color fill, @NotNull Color background,
                                                  @NotNull BasicStroke stroke) {
        SimpleDrawStyle style = new SimpleDrawStyle();
        style._linePaint = line;
        style._textPaint = text;
        style._fillPaint = fill;
        style._background = background;
        style._lineStroke = stroke;
        style._font = font;
        style._fontMetrics = getFontMetrics(font);
        return style;
    }

    /**
     * Gets the size of texts, also without a screen.
     */
    public static @NotNull FontMetrics getFontMetrics(@NotNull Font font) {
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        try {
            return g2.getFontMetrics(font);
        } finally {
            g2.dispose();
        }
    }
}
