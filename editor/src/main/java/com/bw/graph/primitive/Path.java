package com.bw.graph.primitive;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.util.Geometry;
import com.bw.svg.SVGAttribute;
import com.bw.svg.SVGElement;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

/**
 * A Path.
 */
public class Path extends DrawPrimitive<JComponent> {

    /**
     * Edge mode.
     */
    public enum Mode {
        /**
         * Quad
         */
        Quad,
        /**
         * Simple line
         */
        Straight,

    }

    /**
     * Small enough that curves don't touch states beside the path.
     */
    private static final float MIN_HANDLE_LENGTH = 10;

    /**
     * Edge mode.
     */
    protected Mode _mode = Mode.Quad;

    /**
     * Control points.
     */
    protected List<PathControlPoint> _controlPoints = new ArrayList<>();

    /**
     * The edge path, created during draw.
     */
    protected @Nullable Path2D _path2D;

    /**
     * The buffered translated arrow shape for the path end.
     */
    protected @Nullable Shape _arrowEndTranslated;

    /**
     * Buffered control point coordinates.
     */
    protected Point2D.Float[] _coordinates = new Point2D.Float[0];

    /**
     * Reused arrow path template.
     */
    protected Path2D _arrow = new Path2D.Float();

    /**
     * Creates a new Path Primitive.<br>
     * Control Points are dynamically created and bound.
     *
     * @param config The configuration to use.
     * @param style  The style or null if default style shall be used.
     * @param flags  Bitwise combination of flag-bits.
     */
    public Path(@NotNull GraphConfiguration config,
                @NotNull DrawStyle style, int flags) {
        super(0, 0, config, style, flags);

        _arrow.moveTo(-2f * config._connectorSize, -config._connectorSize);
        _arrow.lineTo(0, 0);
        _arrow.lineTo(-2f * config._connectorSize, config._connectorSize);
        _arrow.closePath();
    }

    /**
     * Draws for given context.<br>
     * Paths don't use relative positions or insets.
     * This override draws a path along the absolute points of the control points.
     *
     * @param g2 The graphics context
     */
    @Override
    public void draw(@NotNull Graphics2D g2) {
        updatePath();
        g2.setStroke(_style.getLineStroke());
        g2.setPaint(_style.getLinePaint());
        g2.draw(_path2D);
        if (_arrowEndTranslated != null)
            g2.fill(_arrowEndTranslated);
    }

    /**
     * Creates the path again if a control point was moved.
     */
    private void updatePath() {
        final Point2D.Float pt = new Point2D.Float();
        boolean recreatePath = _path2D == null;
        for (int i = 0; i < _coordinates.length; ++i) {
            _controlPoints.get(i).getControlPosition(pt);
            if (pt.x != _coordinates[i].x || pt.y != _coordinates[i].y) {
                recreatePath = true;
                _coordinates[i].setLocation(pt);
            }
        }
        if (!recreatePath)
            return;

        _path2D = new Path2D.Float();
        _arrowEndTranslated = null;
        final int LI = _coordinates.length - 1;
        if (LI >= 0)
            _path2D.moveTo(_coordinates[0].x, _coordinates[0].y);
        if (LI > 0) {
            switch (_mode) {
                case Quad -> addCurves();
                case Straight -> {
                    for (int i = 1; i <= LI; ++i)
                        _path2D.lineTo(_coordinates[i].x, _coordinates[i].y);
                }
            }
            AffineTransform aft = new AffineTransform();
            aft.translate(_coordinates[LI].x, _coordinates[LI].y);
            aft.rotate(getEndAngle());
            _arrowEndTranslated = aft.createTransformedShape(_arrow);
        }
    }

    /**
     * Adds a curve to each point. Curves that meet at a point have the same direction there, so the path has no bends.
     */
    private void addCurves() {
        final int LI = _coordinates.length - 1;
        // The direction at the start is not defined, the first curve only depends on its end.
        Point2D.Float startDirection = null;
        for (int i = 1; i <= LI; ++i) {
            final Point2D.Float start = _coordinates[i - 1];
            final Point2D.Float end = _coordinates[i];
            final Point2D.Float endDirection = i == LI ? getEndDirection() : getDirectionAt(i);
            float endLength = getHandleLength(start, end, endDirection);
            if (i == LI) {
                // The arrow needs some space to show in the right direction.
                endLength = Math.max(endLength, Math.min((float) start.distance(end) / 2, 4f * _config._connectorSize));
            }
            final float ex = end.x - endDirection.x * endLength;
            final float ey = end.y - endDirection.y * endLength;
            if (startDirection == null) {
                _path2D.quadTo(ex, ey, end.x, end.y);
            } else {
                final float startLength = getHandleLength(start, end, startDirection);
                _path2D.curveTo(start.x + startDirection.x * startLength, start.y + startDirection.y * startLength,
                        ex, ey, end.x, end.y);
            }
            startDirection = endDirection;
        }
    }

    /**
     * Gets the direction at the last point.
     */
    private @NotNull Point2D.Float getEndDirection() {
        final int LI = _coordinates.length - 1;
        final Point2D.Float direction = _controlPoints.get(LI).getEndDirection();
        return direction != null ? direction
                : new Point2D.Float(_coordinates[LI].x < _coordinates[LI - 1].x ? -1 : 1, 0);
    }

    /**
     * Gets the direction at a point between start and end.<br>
     * It is horizontal or vertical if the path turns back there or if one of the neighbours is in this direction. So
     * the curves stay between their points, e.g. they don't touch states the path leads around.
     */
    private @NotNull Point2D.Float getDirectionAt(int index) {
        final Point2D.Float point = _coordinates[index];
        final Point2D.Float previous = _coordinates[index - 1];
        final Point2D.Float next = _coordinates[index + 1];
        final float x = getSlope(point.x - previous.x, next.x - point.x);
        final float y = getSlope(point.y - previous.y, next.y - point.y);
        if (x != 0 || y != 0)
            return normalize(x, y);

        // A corner, use the direction between both lines.
        final Point2D.Float in = normalize(point.x - previous.x, point.y - previous.y);
        final Point2D.Float out = normalize(next.x - point.x, next.y - point.y);
        final Point2D.Float middle = normalize(in.x + out.x, in.y + out.y);
        return middle.x != 0 || middle.y != 0 ? middle : in;
    }

    /**
     * Gets the harmonic mean of two distances or 0 if they have different directions.
     */
    private static float getSlope(float in, float out) {
        return in * out > 0 ? 2 * in * out / (in + out) : 0;
    }

    private static @NotNull Point2D.Float normalize(float x, float y) {
        final float length = (float) Math.hypot(x, y);
        // Tiny lengths are rounding errors of opposite directions.
        return length < 0.001f ? new Point2D.Float() : new Point2D.Float(x / length, y / length);
    }

    /**
     * Gets the distance between an end of a curve and its control point: half of the way in the direction, but not
     * beside the other end. If this way is very short, the curve would look like a corner, so there is a minimum.
     */
    private static float getHandleLength(@NotNull Point2D.Float start, @NotNull Point2D.Float end,
                                         @NotNull Point2D.Float direction) {
        final float dx = (end.x - start.x) * direction.x;
        final float dy = (end.y - start.y) * direction.y;
        float length = Float.MAX_VALUE;
        if (direction.x != 0)
            length = Math.min(length, dx / (direction.x * direction.x));
        if (direction.y != 0)
            length = Math.min(length, dy / (direction.y * direction.y));
        // The other end is in a different direction, e.g. at corners.
        final float quarter = (float) start.distance(end) / 4;
        return length > 0 && length < Float.MAX_VALUE ? Math.max(length / 2, Math.min(quarter, MIN_HANDLE_LENGTH)) : quarter;
    }

    /**
     * Gets the direction of the path at the arrow: the line from the point where the arrow starts to the end.
     */
    private double getEndAngle() {
        final Point2D.Float end = _coordinates[_coordinates.length - 1];
        final float arrowLength = 2f * _config._connectorSize;
        final double[] seg = new double[6];
        Point2D.Double start = null;
        for (PathIterator pi = _path2D.getPathIterator(null, 0.5); !pi.isDone(); pi.next()) {
            pi.currentSegment(seg);
            if (start == null || end.distance(seg[0], seg[1]) >= arrowLength)
                start = new Point2D.Double(seg[0], seg[1]);
        }
        return Math.atan2(end.y - start.y, end.x - start.x);
    }

    /**
     * Gets the bounds of the drawn path, including the arrow.
     *
     * @return The bounds in absolute coordinates.
     */
    public @NotNull Rectangle2D.Float getAbsoluteBounds() {
        updatePath();
        final Rectangle2D.Float bounds = new Rectangle2D.Float();
        bounds.setRect(_arrowEndTranslated == null ? _path2D.getBounds2D()
                : _path2D.getBounds2D().createUnion(_arrowEndTranslated.getBounds2D()));
        return bounds;
    }

    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
        // unused
    }

    @Override
    protected @NotNull Dimension2DFloat getInnerDimension(@Nullable Graphics2D graphics) {
        return new Dimension2DFloat(0, 0);
    }

    @Override
    protected void toSVGIntern(@NotNull SVGWriter sw, @NotNull Graphics2D g2, @NotNull Point2D.Float pos) {
        updatePath();
        if (_arrowEndTranslated == null)
            return;
        final StringBuilder pathB = new StringBuilder();
        final float[] seg = new float[6];
        for (PathIterator pi = _path2D.getPathIterator(null); !pi.isDone(); pi.next()) {
            switch (pi.currentSegment(seg)) {
                case PathIterator.SEG_MOVETO -> appendPoints(pathB, 'M', seg, 1);
                case PathIterator.SEG_LINETO -> appendPoints(pathB, 'L', seg, 1);
                case PathIterator.SEG_QUADTO -> appendPoints(pathB, 'Q', seg, 2);
                case PathIterator.SEG_CUBICTO -> appendPoints(pathB, 'C', seg, 3);
                default -> throw new IllegalStateException("Unexpected segment");
            }
        }
        sw.startElement(SVGElement.g);
        sw.startElement(SVGElement.path);
        sw.writeAttribute(SVGAttribute.Fill, (Paint) null);
        sw.writeAttribute(SVGAttribute.Stroke, _style.getLinePaint());
        sw.writeStrokeWidth(_style.getStrokeWidth());
        sw.writeAttribute(SVGAttribute.D, pathB.toString());
        sw.endElement();
        sw.writeShape(_arrowEndTranslated, 1, _style.getLinePaint(), null, 0);
        sw.endElement();
    }

    static final float _precisionFactor = 10 * 10 * 10;

    private static void appendPoints(@NotNull StringBuilder pathB, char command, float @NotNull [] coordinates, int count) {
        pathB.append(command);
        for (int i = 0; i < 2 * count; ++i) {
            if (i > 0)
                pathB.append(' ');
            pathB.append(SVGWriter.floatToString(coordinates[i], _precisionFactor));
        }
    }

    /**
     * Adds a point at the end of the path.
     *
     * @param pt The new point
     */
    public void addPoint(@NotNull PathControlPoint pt) {
        insertPoint(_controlPoints.size(), pt);
    }

    /**
     * Inserts a point.
     *
     * @param index The index of the new point.
     * @param pt    The new point
     */
    public void insertPoint(int index, @NotNull PathControlPoint pt) {
        _controlPoints.add(index, pt);
        _path2D = null;

        _coordinates = new Point2D.Float[_controlPoints.size()];
        for (int i = 0; i < _coordinates.length; ++i)
            _coordinates[i] = new Point2D.Float(0, 0);
    }

    /**
     * Gets the number of points, including start and end.
     *
     * @return The number of points.
     */
    public int getPointCount() {
        return _controlPoints.size();
    }

    /**
     * Get the shortest squared distance from path to the point.
     *
     * @param pt The reference point.
     * @return The calculated distance.
     */
    public float getDistanceTo(@Nullable Point2D.Float pt) {
        if (pt != null && _coordinates.length > 1) {
            updatePath();
            return Geometry.getClosestPointOnShape(pt, _path2D, 1);
        }
        return Float.MAX_VALUE;
    }

    /**
     * Gets the squared distance of a point to this path.
     *
     * @param ptx The reference x ordinate.
     * @param pty The reference y ordinate.
     * @return the distance.
     */
    public float getDistanceTo(float ptx, float pty) {
        if (_coordinates.length > 1) {
            updatePath();
            return Geometry.getClosestPointOnShape(new Point2D.Float(ptx, pty), _path2D, 1);
        }
        return Float.MAX_VALUE;
    }
}