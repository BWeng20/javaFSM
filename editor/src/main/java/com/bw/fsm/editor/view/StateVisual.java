package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.Alignment;
import com.bw.graph.VisualModel;
import com.bw.graph.primitive.Line;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.primitive.Rectangle;
import com.bw.graph.primitive.Text;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.util.InsetsFloat;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.EdgeVisual;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;

import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Visual to represent a FSM State.
 */
public class StateVisual extends GenericPrimitiveVisual {

    private static final float FINAL_FRAME_DISTANCE = 5;
    private static final float FOCUS_DISTANCE = 3;
    private static final float TEXT_MARGIN = 10;

    private final StateNode _state;
    private final FsmStyles _styles;
    private final Dimension2DFloat _size;
    private Rectangle _connectorFrame;
    /**
     * Height of the list of transitions below the state.
     */
    private float _listHeight;

    /**
     * Create a state.
     *
     * @param state         The state.
     * @param childModel    The model with the inner states or null.
     * @param x             Base X Position, only used if no position is stored.
     * @param y             Base Y Position, only used if no position is stored.
     * @param configuration The configuration.
     * @param styles        The styles.
     * @param editable      True if the name can be edited.
     */
    public StateVisual(StateNode state, VisualModel childModel, float x, float y, FsmGraphConfiguration configuration,
                       FsmStyles styles, boolean editable) {
        super(state, configuration, styles.stateOutline());
        _state = state;
        _styles = styles;
        _vPriority = 1;
        setDisplayName(getLabel(state, state.getDisplayName()));

        PosAndBounds stored = state.getPosition();
        if (stored != null) {
            _size = new Dimension2DFloat(stored.bounds());
            setAbsolutePosition(stored.position(), null);
        } else {
            _size = getDefaultSize(state.getDisplayName(), childModel != null);
            setAbsolutePosition(x, y, null);
        }
        createPrimitives(childModel, editable);
    }

    /**
     * The history is no real state, so it is marked like in UML.
     */
    private static String getLabel(StateNode state, String name) {
        if (state.getKind() != StateNode.Kind.HISTORY) {
            return name;
        }
        return (state.isDeepHistory() ? "H* " : "H ") + name;
    }

    private float getTextHeight() {
        return _styles.stateInner().getFontMetrics().getHeight();
    }

    private float getFinalDistance() {
        return _state.getKind() == StateNode.Kind.FINAL ? FINAL_FRAME_DISTANCE : 0;
    }

    /**
     * Gets the size that is needed for a name.
     */
    private Dimension2DFloat getDefaultSize(String name, boolean hasChildren) {
        float width = Math.max(_styles.stateInner().getFontMetrics().stringWidth(getLabel(_state, name)) + TEXT_MARGIN,
                ((FsmGraphConfiguration) _configuration)._stateMinimalWidth);
        float height = 5 * getTextHeight();
        if (hasChildren) {
            // For a state with internal states (a sub fsm in this context)
            // we need space for the small image of the inner fsm.
            Dimension2DFloat dim = _configuration._innerModelBoxMinDimension;
            InsetsFloat insets = _configuration._innerModelBoxInsets;
            width = Math.max(width, dim._width + insets._right + insets._left);
            height = Math.max(height, dim._height + insets._top + insets._bottom);
        }
        return new Dimension2DFloat(2 * getFinalDistance() + width, 2 * getFinalDistance() + height);
    }

    private void createPrimitives(VisualModel childModel, boolean editable) {
        final float fh = getTextHeight();

        _connectorFrame = new Rectangle(0, 0, _size._width, _size._height, _configuration._stateCornerArcSize,
                _configuration, _state.getKind() == StateNode.Kind.PARALLEL ? _styles.parallel() : _styles.stateOutline(),
                VisualFlags.ALWAYS);
        _connectorFrame.setFill(true);
        addDrawingPrimitive(_connectorFrame);

        Rectangle focus = new Rectangle(-FOCUS_DISTANCE, -FOCUS_DISTANCE, _size._width + 2 * FOCUS_DISTANCE,
                _size._height + 2 * FOCUS_DISTANCE, _configuration._stateCornerArcSize * 1.3f,
                _configuration, _styles.stateFocus(), VisualFlags.ALWAYS);
        focus.setDrawConditionFlags(VisualFlags.HOVER | VisualFlags.SELECTED, true);
        addDrawingPrimitive(focus);

        final float d = getFinalDistance();
        if (d > 0) {
            addDrawingPrimitive(new Rectangle(d, d, _size._width - 2 * d, _size._height - 2 * d,
                    _configuration._stateCornerArcSize - d, _configuration, _styles.stateOutline(), VisualFlags.ALWAYS));
        }

        Text label = new Text(0, d, getDisplayName(), _configuration, _styles.stateInner(), VisualFlags.ALWAYS);
        label.setAlignment(Alignment.Center);
        label.setInsets(fh * 0.25f, 0, 0, 0);
        if (editable) {
            label.setFlags(VisualFlags.EDITABLE);
            label.setEditor(new StateNameEditor(_state));
        }
        addDrawingPrimitive(label);

        addDrawingPrimitive(new Line(d, d + fh * 1.5f, _size._width - d, d + fh * 1.5f,
                _configuration, _styles.stateInner(), VisualFlags.ALWAYS));

        if (childModel != null) {
            ModelPrimitive modelPrimitive = new ModelPrimitive(0, 0, _configuration, _styles.stateInner(), VisualFlags.ALWAYS);
            modelPrimitive.setAlignment(Alignment.Center);
            modelPrimitive.setInsets(_configuration._innerModelBoxInsets);
            modelPrimitive.setChildModel(childModel);
            addDrawingPrimitive(modelPrimitive);
        }
    }

    /**
     * Gets the state that is shown.
     *
     * @return The state. Never null.
     */
    public StateNode getState() {
        return _state;
    }

    /**
     * Gets the current position and size of the frame, as it is stored in the file.
     */
    public PosAndBounds getPosAndBounds() {
        Point2D.Float position = getAbsolutePosition();
        return new PosAndBounds(position,
                new Rectangle2D.Float(position.x, position.y, _size._width, _size._height));
    }

    /**
     * Gets the position and size for another name. States are only enlarged.
     *
     * @return null if the current size is sufficient.
     */
    public PosAndBounds getPosAndBoundsFor(String name) {
        PosAndBounds current = getPosAndBounds();
        float width = getDefaultSize(name, false)._width;
        if (width <= _size._width) {
            return null;
        }
        current.bounds().width = width;
        return current;
    }

    /**
     * The focus frame is not part of the bounds, otherwise the state would grow each time it is stored.
     */
    @Override
    public Rectangle2D.Float getAbsoluteBounds2D(Graphics2D g2) {
        // Doesn't depend on fonts, so it is also available before the first drawing.
        updateBounds(g2);
        return super.getAbsoluteBounds2D(g2);
    }

    @Override
    protected void updateBounds(Graphics2D graphics) {
        _absoluteBounds.setRect(_absolutePosition.x, _absolutePosition.y, _size._width, _size._height);
    }

    @Override
    public String toString() {
        return _state.toString();
    }

    /**
     * The sides of a state where transitions can be connected.
     */
    private enum Side {
        LEFT, RIGHT, TOP, BOTTOM
    }

    /**
     * A connector without a stored position.
     *
     * @param connector The connector.
     * @param other     The point the edge leads to: the next point of the path or the center of the visuals at the other end.
     */
    private record OpenConnector(ConnectorVisual connector, Point2D.Double other) {
    }

    private static Point2D.Double getCenter(List<Visual> visuals) {
        Rectangle2D.Float bounds = null;
        for (Visual visual : visuals) {
            Point2D.Float position = visual.getAbsolutePosition();
            Rectangle2D.Float visualBounds = visual instanceof StateVisual ? visual.getAbsoluteBounds2D(null)
                    : new Rectangle2D.Float(position.x, position.y, 0, 0);
            if (bounds == null) {
                bounds = visualBounds;
            } else {
                bounds.add(visualBounds);
            }
        }
        return bounds == null ? new Point2D.Double() : new Point2D.Double(bounds.getCenterX(), bounds.getCenterY());
    }

    private static Point2D.Double getOther(EdgeVisual edge, ConnectorVisual connector, List<Visual> visuals) {
        Point2D.Float point = edge instanceof TransitionVisual transition ? transition.getRoutePointAt(connector) : null;
        return point == null ? getCenter(visuals) : new Point2D.Double(point.x, point.y);
    }

    private Side getSide(Point2D.Double other) {
        Rectangle2D.Float bounds = getPosAndBounds().bounds();
        if (other.x > bounds.getMaxX()) {
            return Side.RIGHT;
        } else if (other.x < bounds.getMinX()) {
            return Side.LEFT;
        }
        return other.y < bounds.getCenterY() ? Side.TOP : Side.BOTTOM;
    }

    /**
     * Places the connectors that are attached to this state visual and have no stored position.
     * They are distributed on the sides that show to the other end of the edges.
     *
     * @param edgeVisuals The edges
     */
    void placeConnectors(List<EdgeVisual> edgeVisuals) {
        Map<Side, List<OpenConnector>> sides = new EnumMap<>(Side.class);
        for (EdgeVisual edgeVisual : edgeVisuals) {
            ConnectorVisual source = edgeVisual.getSourceConnector();
            if (source.getParentVisual() == this && source.getRelativePosition() == null) {
                Point2D.Double other = getOther(edgeVisual, source, edgeVisual.getTargetVisuals());
                sides.computeIfAbsent(getSide(other), side -> new ArrayList<>()).add(new OpenConnector(source, other));
            }
            for (ConnectorVisual target : edgeVisual.getTargetConnectors()) {
                if (target.getParentVisual() == this && target.getRelativePosition() == null) {
                    Point2D.Double other = getOther(edgeVisual, target, List.of(source.getParentVisual()));
                    sides.computeIfAbsent(getSide(other), side -> new ArrayList<>()).add(new OpenConnector(target, other));
                }
            }
        }
        sides.forEach(this::placeConnectors);
    }

    private void placeConnectors(Side side, List<OpenConnector> connectors) {
        boolean isVertical = side == Side.LEFT || side == Side.RIGHT;
        connectors.sort(Comparator.comparingDouble(c -> isVertical ? c.other().y : c.other().x));
        InsetsFloat insets = _configuration._innerModelBoxInsets;
        float distance = (isVertical ? _size._height : _size._width) / connectors.size();
        float position = distance / 2f;
        for (OpenConnector open : connectors) {
            // If the real target is an inner state, the edge ends at the image of the inner states.
            boolean isInner = open.connector().getTargetedParentChild() != null;
            switch (side) {
                case LEFT -> open.connector().setRelativePosition(isInner ? insets._left : 0, position);
                case RIGHT -> open.connector().setRelativePosition(
                        _size._width - (isInner ? insets._right : 0), position);
                case TOP -> open.connector().setRelativePosition(position, isInner ? insets._top : 0);
                case BOTTOM -> open.connector().setRelativePosition(position,
                        _size._height - (isInner ? insets._bottom : 0));
            }
            position += distance;
        }
    }

    Dimension2DFloat getSize() {
        return _size;
    }

    void setListHeight(float height) {
        _listHeight = height;
    }

    float getListHeight() {
        return _listHeight;
    }

    @Override
    public Shape getConnectorShape() {
        return _connectorFrame.getShape();
    }

    @Override
    public Visual getVisualAt(float x, float y) {
        return this;
    }
}
