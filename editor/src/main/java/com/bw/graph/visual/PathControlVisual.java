package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.PathControlPoint;
import com.bw.graph.primitive.Rectangle;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;

/**
 * A control point of an edge that can be moved. Only visible if the edge is selected.<br>
 * The position is fixed or calculated. If a calculated point is moved, it keeps the new position.
 */
public class PathControlVisual extends Visual implements PathControlPoint {
    private static final float RADIUS = 3;
    private DrawPrimitive<JComponent> _primitive;

    /**
     * Provides the position of a calculated point.
     */
    private final @Nullable PathControlPoint _calculated;
    private boolean _isMoved;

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
     * Creates a control point with a fixed position.
     */
    public PathControlVisual(@NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        this(configuration, style, null);
    }

    /**
     * Creates a control point.
     *
     * @param style      The style, also defines how the point is filled.
     * @param calculated Provides the position until the point is moved. Null for a fixed position.
     */
    public PathControlVisual(@NotNull GraphConfiguration configuration, @NotNull DrawStyle style,
                             @Nullable PathControlPoint calculated) {
        super(null, configuration, style);
        this._vPriority = 3;
        this._calculated = calculated;
        Rectangle rectangle = new Rectangle(-RADIUS, -RADIUS, 2 * RADIUS, 2 * RADIUS, 0, _configuration, _style, VisualFlags.ALWAYS);
        rectangle.setFill(true);
        this._primitive = rectangle;
    }

    /**
     * True if this point belongs to the default form of the edge.
     */
    public boolean isCalculated() {
        return _calculated != null;
    }

    private void updatePosition() {
        if (_calculated != null && !_isMoved) {
            final Point2D.Float pt = new Point2D.Float();
            _calculated.getControlPosition(pt);
            if (!pt.equals(_absolutePosition)) {
                _absolutePosition.setLocation(pt);
                resetBounds();
            }
        }
    }

    private boolean isVisible() {
        final SingleTargetEdgeVisual edge = getEdgeVisual();
        return isFlagSet(VisualFlags.SELECTED) || (edge != null && edge.isSelected());
    }

    @Override
    public void draw(@NotNull Graphics2D g2) {
        updatePosition();
        super.draw(g2);
    }

    /**
     * Points that are not visible can't be moved.
     */
    @Override
    public boolean containsPoint(float x, float y) {
        updatePosition();
        return isVisible() && super.containsPoint(x, y);
    }

    @Override
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        updatePosition();
        return super.getAbsoluteBounds2D(g2);
    }

    @Override
    public @NotNull Point2D.Float getAbsolutePosition() {
        updatePosition();
        return super.getAbsolutePosition();
    }

    @Override
    public void getAbsolutePosition(@NotNull Point2D.Float pt) {
        updatePosition();
        super.getAbsolutePosition(pt);
    }

    @Override
    public void startDrag(float x, float y) {
        updatePosition();
        _isMoved = true;
        super.startDrag(x, y);
    }

    @Override
    public @Nullable EditAction endDrag() {
        final EditAction action = super.endDrag();
        _isMoved = action != null;
        return action;
    }

    /**
     * Draws for given context.
     *
     * @param g2 The graphics context
     */
    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
        if (isVisible()) {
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

