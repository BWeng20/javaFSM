package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.editor.action.MoveAction;
import com.bw.graph.primitive.Circle;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.primitive.PathControlPoint;
import com.bw.graph.util.Geometry;
import com.bw.graph.util.InsetsFloat;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;

/**
 * Used to visualize connectors in different modes.<br>
 * Draws a circle at base position.
 */
public class ConnectorVisual extends Visual implements PathControlPoint {
    /**
     * All primitives of this connector.<br>
     * Additional primitives may be added by inheritances.
     */
    protected List<DrawPrimitive<JComponent>> _primitives = new ArrayList<>();

    /**
     * The radius of the connector circle.
     */
    protected float _radius;

    private @Nullable SingleTargetEdgeVisual _edgeVisual;

    /**
     * Relative position to parent visual.
     */
    protected @Nullable Point2D.Float _relativePosition;

    private final Point2D.Float _dragPosition = new Point2D.Float(0, 0);

    private final Point2D.Float _startDragRelativePosition = new Point2D.Float(0, 0);

    private @Nullable Visual _targetedParentChild;

    /**
     * Creates a new Primitive.
     *
     * @param parent The connected visual (not the edge itself!).
     * @param flags  The initial flags. @see {@link VisualFlags}
     */
    public ConnectorVisual(@NotNull Visual parent, @NotNull GraphConfiguration configuration, @NotNull DrawStyle style,
                           int flags) {
        super(null, configuration, style);
        this._parent = parent;
        this._radius = _configuration._connectorSize;
        this._primitives.add(new Circle(0, 0, _radius, _configuration, _style, flags));
        this._vPriority = 3;
    }

    /**
     * Sets the edge.
     *
     * @param edgeVisual The connected edge.
     */
    public void setEdgeVisual(@NotNull SingleTargetEdgeVisual edgeVisual) {
        this._edgeVisual = edgeVisual;
    }

    /**
     * Gets the edge.
     *
     * @return The connected edge or null.
     */
    public @Nullable SingleTargetEdgeVisual getEdgeVisual() {
        return _edgeVisual;
    }


    /**
     * Sets the inner child of the target visual that is the real target.
     *
     * @param parentChild The targeted visual or null
     */
    public void setTargetedParentChild(@Nullable Visual parentChild) {
        _targetedParentChild = parentChild;
    }

    /**
     * Gets the inner child of the target visual that is the real target.
     *
     * @return The targeted visual or null.
     */
    public @Nullable Visual getTargetedParentChild() {
        return _targetedParentChild;
    }

    /**
     * Connectors don't use relative positions or insets.
     *
     * @param g2 The graphics context
     */
    @Override
    public void draw(@NotNull Graphics2D g2) {
        if (isFlagSet(VisualFlags.SELECTED) ||
                (_parent != null && _parent.isFlagSet(VisualFlags.SELECTED)) ||
                (_edgeVisual != null && _edgeVisual.isFlagSet(VisualFlags.SELECTED))) {

            updateAbsolutePosition();
            final Point2D.Float pt = getAbsolutePosition();

            g2.translate(pt.x, pt.y);
            try {
                for (DrawPrimitive<JComponent> primitive : _primitives)
                    primitive.draw(g2);
            } finally {
                g2.translate(-pt.x, -pt.y);
            }
        }
    }

    /**
     * The connector moves together with its parent.
     */
    private void updateAbsolutePosition() {
        getControlPosition(_absolutePosition);
        _absoluteBounds.setRect(_absolutePosition.x - _radius, _absolutePosition.y - _radius, 2 * _radius, 2 * _radius);
    }

    @Override
    public boolean containsPoint(float x, float y) {
        updateAbsolutePosition();
        return super.containsPoint(x, y);
    }

    @Override
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        updateAbsolutePosition();
        return super.getAbsoluteBounds2D(g2);
    }

    /**
     * Draws for given context.
     *
     * @param g2 The graphics context
     */
    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
    }

    @Override
    public @Nullable DrawPrimitive<JComponent> getEditablePrimitiveAt(float x, float y) {
        Point2D.Float pt = new Point2D.Float();
        getAbsolutePosition(pt);
        for (DrawPrimitive<JComponent> primitive : _primitives) {
            if (primitive.getBounds2D(pt, null)
                    .contains(x, y)) {
                primitive.setVisual(this);
                return primitive;
            }
        }
        return null;
    }

    @Override
    public void startDrag(float x, float y) {
        updateAbsolutePosition();
        super.startDrag(x, y);
        _dragPosition.x = x;
        _dragPosition.y = y;
        if (_relativePosition == null) {
            _relativePosition = new Point2D.Float(0, 0);
        }
        _startDragRelativePosition.x = _relativePosition.x;
        _startDragRelativePosition.y = _relativePosition.y;
    }

    @Override
    public @Nullable EditAction endDrag() {
        if (_startDragRelativePosition.x != _relativePosition.x ||
                _startDragRelativePosition.y != _relativePosition.y) {

            return new MoveAction(this, _startDragRelativePosition, _relativePosition, true);
        }

        return null;
    }

    /**
     * Moves the visual by some delta.
     *
     * @param x The X-Delta to move.
     * @param y The Y-Delta to move.
     */
    @Override
    public void dragBy(float x, float y) {
        if (x != 0 || y != 0) {
            setModified();

            Shape connectorShape = _parent.getConnectorShape();
            if (connectorShape != null) {
                _dragPosition.x += x;
                _dragPosition.y += y;

                Point2D.Float absParent = _parent.getAbsolutePosition();

                Point2D.Float pt = new Point2D.Float(_dragPosition.x - absParent.x, _dragPosition.y - absParent.y);
                float distance = Geometry.getClosestPointOnShape(pt, connectorShape, 1);
                if (getConfiguration()._snapMaxSquaredDistance > distance) {
                    // pt is the calculated closed point on the shape in local parent coordinates
                    _absolutePosition.x += pt.x - _relativePosition.x;
                    _absolutePosition.y += pt.y - _relativePosition.y;
                    _relativePosition.x = pt.x;
                    _relativePosition.y = pt.y;
                } else {
                    float xd = _dragPosition.x - _absolutePosition.x;
                    float yd = _dragPosition.y - _absolutePosition.y;
                    _absolutePosition.x += xd;
                    _absolutePosition.y += yd;
                    _relativePosition.x += xd;
                    _relativePosition.y += yd;
                }
                _absoluteBounds.x = _absolutePosition.x - _radius;
                _absoluteBounds.y = _absolutePosition.y - _radius;
            } else {
                _relativePosition.x += x;
                _relativePosition.y += y;
                _absolutePosition.x += x;
                _absolutePosition.y += y;
                _absoluteBounds.x = _absolutePosition.x - _radius;
                _absoluteBounds.y = _absolutePosition.y - _radius;
            }
        }
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
        updateAbsolutePosition();
    }

    @Override
    public void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2) {
        // Nothing to do
    }

    @Override
    public void dispose() {
        super.dispose();
        _primitives.forEach(DrawPrimitive::dispose);
        _primitives.clear();
    }

    @Override
    public void getControlPosition(@NotNull Point2D.Float pt) {
        _parent.getAbsolutePosition(pt);
        if (_relativePosition != null) {
            pt.x += _relativePosition.x;
            pt.y += _relativePosition.y;
        }
    }

    /**
     * Paths end perpendicular to the nearest border of the parent.
     */
    @Override
    public @Nullable Point2D.Float getEndDirection() {
        if (_relativePosition == null)
            return null;
        final Point2D.Float parent = _parent.getAbsolutePosition();
        final Rectangle2D.Float bounds = _parent.getAbsoluteBounds2D(null);
        final float left = Math.abs(parent.x + _relativePosition.x - bounds.x);
        final float right = Math.abs(bounds.width - left);
        final float top = Math.abs(parent.y + _relativePosition.y - bounds.y);
        final float bottom = Math.abs(bounds.height - top);

        final float[] distances = {left, right, top, bottom};
        if (_targetedParentChild != null) {
            // Possibly at the border of the inner model.
            final InsetsFloat insets = _configuration._innerModelBoxInsets;
            distances[0] = Math.min(left, Math.abs(left - insets._left));
            distances[1] = Math.min(right, Math.abs(right - insets._right));
            distances[2] = Math.min(top, Math.abs(top - insets._top));
            distances[3] = Math.min(bottom, Math.abs(bottom - insets._bottom));
        }
        int nearest = 0;
        for (int i = 1; i < distances.length; ++i) {
            if (distances[i] < distances[nearest])
                nearest = i;
        }
        return switch (nearest) {
            case 0 -> new Point2D.Float(1, 0);
            case 1 -> new Point2D.Float(-1, 0);
            case 2 -> new Point2D.Float(0, 1);
            default -> new Point2D.Float(0, -1);
        };
    }

    @Override
    public @NotNull List<DrawPrimitive<JComponent>> getPrimitives() {
        return Collections.unmodifiableList(_primitives);
    }

    /**
     * Sets the position of the connector, relative to its parent.
     *
     * @param x The X offset.
     * @param y The Y offset.
     */
    public void setRelativePosition(float x, float y) {
        if (_relativePosition == null)
            _relativePosition = new Point2D.Float(x, y);
        else {
            _relativePosition.x = x;
            _relativePosition.y = y;
        }
        resetBounds();
    }

    /**
     * Gets the relative position of the connector.
     *
     * @return The position or null (if not yet set).
     */
    public @Nullable Point2D.Float getRelativePosition() {
        return _relativePosition;
    }


    @Override
    public String toString() {
        return "->" + _parent;
    }
}

