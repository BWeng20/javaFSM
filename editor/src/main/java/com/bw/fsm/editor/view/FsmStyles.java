package com.bw.fsm.editor.view;

import com.bw.graph.DrawStyle;
import com.bw.graph.SimpleDrawStyle;
import com.bw.graph.util.ImageUtil;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/**
 * The styles for all parts of the diagram.
 *
 * @param start        Start nodes.
 * @param stateOutline Outline of the states.
 * @param parallel     Outline of parallel states.
 * @param stateInner   Inner drawings of the states.
 * @param stateFocus   The frame around selected states.
 * @param edge         Transitions.
 * @param background   Color of the background.
 */
public record FsmStyles(DrawStyle start, DrawStyle stateOutline, DrawStyle parallel, DrawStyle stateInner,
                        DrawStyle stateFocus, DrawStyle edge, Color background) {

    /**
     * Creates all styles for two colors.
     */
    public static FsmStyles create(Font font, Color foreground, Color background) {
        SimpleDrawStyle start = createStyle(font, foreground, foreground, background, new BasicStroke(1));
        SimpleDrawStyle outline = createStyle(font, foreground, background, background, new BasicStroke(2));
        SimpleDrawStyle parallel = createStyle(font, foreground, background, background, new BasicStroke(2,
                BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{7, 4}, 0));
        SimpleDrawStyle inner = createStyle(font, foreground, background, background, new BasicStroke(1));
        SimpleDrawStyle focus = createStyle(font, Color.GRAY, background, background, new BasicStroke(2.0f,
                BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER, 10.0f, new float[]{5}, 0.0f));
        return new FsmStyles(start, outline, parallel, inner, focus, inner, background);
    }

    /**
     * Creates the same styles with another color for lines and texts.
     */
    public FsmStyles withForeground(Color foreground) {
        return create(edge.getFont(), foreground, background);
    }

    private static SimpleDrawStyle createStyle(Font font, Color line, Color fill, Color background, BasicStroke stroke) {
        SimpleDrawStyle style = new SimpleDrawStyle();
        style._linePaint = line;
        style._textPaint = line;
        style._fillPaint = fill;
        style._background = background;
        style._lineStroke = stroke;
        style._font = font;
        style._fontMetrics = getFontMetrics(font);
        return style;
    }

    private static FontMetrics getFontMetrics(Font font) {
        Graphics2D g2 = ImageUtil.createMeasureGraphics();
        try {
            return g2.getFontMetrics(font);
        } finally {
            g2.dispose();
        }
    }
}
