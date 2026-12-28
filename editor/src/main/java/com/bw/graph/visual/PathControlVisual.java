package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.PathControlPoint;
import com.bw.graph.primitive.Rectangle;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;

/**
 * A control point of an edge that can be moved. Only drawn if the edge is selected.
 */
public class PathControlVisual extends Visual implements PathControlPoint {
    private static final float RADIUS = 3;
    private DrawPrimitive<JComponent> _primitive;

    /**
     * Sets the edge.
     *
     * @param edgeVisual The connected edge.
     */
    public void setEdgeVisual(@NotNull SingleTargetEdgeVisual edgeVisual) {
        this._parent = edgeVisual;
    }

    /**
     * Gets the edge.
     *
     * @return The connected edge or null.
     */
    public @Nullable SingleTargetEdgeVisual getEdgeVisual() {
        return (SingleTargetEdgeVisual) _parent;
    }


    /**
     * Creates a new Primitive.
     */
    public PathControlVisual(@NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(null, configuration, style);
        this._vPriority = 3;
        this._primitive = new Rectangle(-RADIUS, -RADIUS, 2 * RADIUS, 2 * RADIUS, 0, _configuration, _style, VisualFlags.ALWAYS);
    }

    /**
     * Draws for given context.
     *
     * @param g2 The graphics context
     */
    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
        if (isFlagSet(VisualFlags.SELECTED) || (_parent != null && _parent.isFlagSet(VisualFlags.SELECTED))) {
            _primitive.draw(g2);
        }
    }

    @Override
    public @NotNull DrawPrimitive<JComponent> getEditablePrimitiveAt(float x, float y) {
        _primitive.setVisual(this);
        return _primitive;
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
        _absoluteBounds.setRect(_primitive.getBounds2D(_absolutePosition.x, _absolutePosition.y, graphics));
    }

    @Override
    public void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2) {
        // Nothing to do
    }

    @Override
    public void dispose() {
        super.dispose();
        _primitive = null;
    }

    @Override
    public void getControlPosition(@NotNull Point2D.Float pt) {
        getAbsolutePosition(pt);
    }

    @Override
    public @NotNull List<DrawPrimitive<JComponent>> getPrimitives() {
        return Collections.singletonList(_primitive);
    }
}

