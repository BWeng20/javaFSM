package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.Line;
import com.bw.graph.primitive.Rectangle;
import com.bw.graph.primitive.Text;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.VisualFlags;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import javax.swing.JComponent;

/**
 * A transition without a target in the shown diagram: it has no target at all, or it leaves the shown state.<br>
 * It is a line of the list below its source and moves together with it.
 */
class TransitionRowVisual extends GenericPrimitiveVisual {

    private static final float INDENT = 10;
    private static final float TEXT_X = 20;
    private static final float TEXT_MARGIN = 3;

    private final StateVisual _source;
    private final TransitionNode _transition;
    /**
     * Distance to the lower border of the source.
     */
    private final float _distance;
    private final float _textWidth;
    private final float _height;

    TransitionRowVisual(@NotNull StateVisual source, @NotNull TransitionNode transition, @NotNull String text,
                        float distance, @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        super(null, configuration, styles.edge());
        _source = source;
        _transition = transition;
        _distance = distance;
        _textWidth = getTextWidth(text, styles);
        _height = getHeight(styles);
        _vPriority = 2;

        addDrawingPrimitive(new Line(INDENT, -distance, INDENT, _height / 2, configuration, _style, VisualFlags.ALWAYS));
        addDrawingPrimitive(new Line(INDENT, _height / 2, TEXT_X - TEXT_MARGIN, _height / 2, configuration, _style,
                VisualFlags.ALWAYS));
        addDrawingPrimitive(new Text(TEXT_X, 0, text, configuration, _style, VisualFlags.ALWAYS));
        Rectangle focus = new Rectangle(TEXT_X - TEXT_MARGIN, 0, _textWidth + 2 * TEXT_MARGIN, _height, 0,
                configuration, styles.stateFocus(), VisualFlags.ALWAYS);
        focus.setDrawConditionFlags(VisualFlags.HOVER | VisualFlags.SELECTED, true);
        addDrawingPrimitive(focus);
        followSource();
    }

    private static float getTextWidth(@NotNull String text, @NotNull FsmStyles styles) {
        return styles.edge().getFontMetrics().stringWidth(text);
    }

    static float getHeight(@NotNull FsmStyles styles) {
        return styles.edge().getFontMetrics().getHeight();
    }

    /**
     * Gets the needed width, from the left border of the source.
     */
    static float getWidth(@NotNull String text, @NotNull FsmStyles styles) {
        return TEXT_X + getTextWidth(text, styles) + TEXT_MARGIN;
    }

    @NotNull TransitionNode getTransition() {
        return _transition;
    }

    private void followSource() {
        Point2D.Float position = _source.getAbsolutePosition();
        setAbsolutePosition(position.x, position.y + _source.getSize()._height + _distance, null);
    }

    @Override
    public void draw(@NotNull Graphics2D g2) {
        followSource();
        super.draw(g2);
    }

    @Override
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        followSource();
        return super.getAbsoluteBounds2D(g2);
    }

    @Override
    public void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2) {
        followSource();
        super.toSVG(sw, g2);
    }

    /**
     * Without the usual tolerance, otherwise the neighbours would be found.
     */
    @Override
    public boolean containsPoint(float x, float y) {
        followSource();
        return x >= _absolutePosition.x + INDENT && x < _absolutePosition.x + TEXT_X + _textWidth + TEXT_MARGIN
                && y >= _absolutePosition.y && y < _absolutePosition.y + _height;
    }

    @Override
    public @Nullable DrawPrimitive<JComponent> getEditablePrimitiveAt(float x, float y) {
        return null;
    }

    /**
     * Has a fixed place.
     */
    @Override
    public void dragBy(float x, float y) {
        // Nothing to do
    }

    @Override
    public String toString() {
        return _source + " " + _transition.getData();
    }
}
