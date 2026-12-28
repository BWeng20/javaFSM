package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.Alignment;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.action.EditAction;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Visual to represent a FSM State.
 */
public class StateVisual extends GenericPrimitiveVisual {

    private static final float FINAL_FRAME_DISTANCE = 5;
    private static final float FOCUS_DISTANCE = 3;
    private static final float TEXT_MARGIN = 10;
    /**
     * Distance of the lines that mark the corner for changing the size.
     */
    private static final float RESIZE_DISTANCE = 3;
    private static final float RESIZE_AREA = 12;

    private final StateNode _state;
    private final FsmStyles _styles;
    private final Dimension2DFloat _size;
    private final @Nullable VisualModel _childModel;
    private final boolean _editable;
    private Rectangle _connectorFrame;
    /**
     * The connectors at this state.
     */
    private final List<ConnectorVisual> _connectors = new ArrayList<>();
    /**
     * Bounds before the size was changed. Null if the size is not changed by the user at the moment.
     */
    private @Nullable PosAndBounds _resizeStart;
    /**
     * Positions of the connectors before the size was changed.
     */
    private @Nullable List<Point2D.Float> _resizeConnectors;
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
    public StateVisual(@NotNull StateNode state, @Nullable VisualModel childModel, float x, float y,
                       @NotNull FsmGraphConfiguration configuration, @NotNull FsmStyles styles, boolean editable) {
        super(state, configuration, styles.stateOutline());
        _state = state;
        _styles = styles;
        _vPriority = 1;
        setDisplayName(getLabel(state, state.getDisplayName()));

        PosAndBounds stored = state.getPosition();
        if (stored != null) {
            _size = new Dimension2DFloat(stored.bounds());
            if (childModel != null) {
                // Possibly, there were no inner states when the size was stored.
                Dimension2DFloat minimum = getDefaultSize(state.getDisplayName(), true);
                _size._width = Math.max(_size._width, minimum._width);
                _size._height = Math.max(_size._height, minimum._height);
            }
            setAbsolutePosition(stored.position(), null);
        } else {
            _size = getDefaultSize(state.getDisplayName(), childModel != null);
            setAbsolutePosition(x, y, null);
        }
        _childModel = childModel;
        _editable = editable;
        createPrimitives(childModel, editable);
    }

    /**
     * The history is no real state, so it is marked like in UML.
     */
    private static @NotNull String getLabel(@NotNull StateNode state, @NotNull String name) {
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
    private @NotNull Dimension2DFloat getDefaultSize(@NotNull String name, boolean hasChildren) {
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

    private void createPrimitives(@Nullable VisualModel childModel, boolean editable) {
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

        for (float length : new float[]{4, 8}) {
            Line handle = new Line(_size._width - RESIZE_DISTANCE - length, _size._height - RESIZE_DISTANCE,
                    _size._width - RESIZE_DISTANCE, _size._height - RESIZE_DISTANCE - length,
                    _configuration, _styles.stateInner(), VisualFlags.ALWAYS);
            handle.setDrawConditionFlags(VisualFlags.SELECTED, true);
            addDrawingPrimitive(handle);
        }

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
            InsetsFloat insets = _configuration._innerModelBoxInsets;
            modelPrimitive.setInsets(insets);
            modelPrimitive.setBoxSize(new Dimension2DFloat(_size._width - insets._left - insets._right,
                    _size._height - insets._top - insets._bottom));
            modelPrimitive.setChildModel(childModel);
            addDrawingPrimitive(modelPrimitive);
        }
    }

    /**
     * Gets the state that is shown.
     *
     * @return The state. Never null.
     */
    public @NotNull StateNode getState() {
        return _state;
    }

    /**
     * Gets the current position and size of the frame, as it is stored in the file.
     */
    public @NotNull PosAndBounds getPosAndBounds() {
        Point2D.Float position = getAbsolutePosition();
        return new PosAndBounds(position,
                new Rectangle2D.Float(position.x, position.y, _size._width, _size._height));
    }

    /**
     * Gets the position and size that is needed to show inner states.
     */
    @NotNull PosAndBounds getPosAndBoundsWithChildren() {
        PosAndBounds current = getPosAndBounds();
        Dimension2DFloat minimum = getDefaultSize(_state.getDisplayName(), true);
        current.bounds().width = Math.max(_size._width, minimum._width);
        current.bounds().height = Math.max(_size._height, minimum._height);
        return current;
    }

    /**
     * Converts a stored position of a connector. The shown state is possibly larger than the stored one.
     */
    @NotNull Point2D.Float fromStored(@NotNull Point2D.Float position) {
        PosAndBounds stored = _state.getPosition();
        return stored == null ? position : stored.scaleTo(getPosAndBounds().bounds(), position);
    }

    /**
     * Converts the position of a connector to the one that has to be stored.
     */
    @NotNull Point2D.Float toStored(@NotNull Point2D.Float position) {
        PosAndBounds stored = _state.getPosition();
        return stored == null ? position : getPosAndBounds().scaleTo(stored.bounds(), position);
    }

    /**
     * Gets the position and size for another name. States are only enlarged.
     *
     * @return null if the current size is sufficient.
     */
    public @Nullable PosAndBounds getPosAndBoundsFor(@NotNull String name) {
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
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        // Doesn't depend on fonts, so it is also available before the first drawing.
        updateBounds(g2);
        return super.getAbsoluteBounds2D(g2);
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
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
    private record OpenConnector(@NotNull ConnectorVisual connector, @NotNull Point2D.Double other) {
    }

    private static @NotNull Point2D.Double getCenter(@NotNull List<Visual> visuals) {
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

    private static @NotNull Point2D.Double getOther(@NotNull EdgeVisual edge, @NotNull ConnectorVisual connector,
                                                    @NotNull List<Visual> visuals) {
        Point2D.Float point = edge instanceof TransitionVisual transition ? transition.getRoutePointAt(connector) : null;
        return point == null ? getCenter(visuals) : new Point2D.Double(point.x, point.y);
    }

    private @NotNull Side getSide(@NotNull Point2D.Double other) {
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
    void placeConnectors(@NotNull List<EdgeVisual> edgeVisuals) {
        edgeVisuals.stream().flatMap(edge -> Stream.concat(Stream.of(edge.getSourceConnector()),
                        edge.getTargetConnectors().stream()))
                .filter(connector -> connector.getParentVisual() == this).forEach(_connectors::add);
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

    private void placeConnectors(@NotNull Side side, @NotNull List<OpenConnector> connectors) {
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

    /**
     * The size is changed at the lower right corner.
     */
    @Override
    public boolean isResizedAt(float x, float y) {
        Rectangle2D.Float bounds = getPosAndBounds().bounds();
        return _editable && x > bounds.getMaxX() - RESIZE_AREA && y > bounds.getMaxY() - RESIZE_AREA;
    }

    @Override
    public void startDrag(float x, float y) {
        super.startDrag(x, y);
        if (isResizedAt(x, y)) {
            _resizeStart = getPosAndBounds();
            _resizeConnectors = _connectors.stream()
                    .map(connector -> new Point2D.Float(connector.getRelativePosition().x, connector.getRelativePosition().y))
                    .toList();
        }
    }

    @Override
    public @NotNull Point2D.Float getDragSpace(@NotNull Graphics2D g2) {
        if (_resizeStart == null) {
            return super.getDragSpace(g2);
        }
        Dimension2DFloat minimum = getDefaultSize(_state.getDisplayName(), _childModel != null);
        return new Point2D.Float(Math.max(0, _size._width - minimum._width), Math.max(0, _size._height - minimum._height));
    }

    @Override
    public void dragBy(float x, float y) {
        if (_resizeStart == null) {
            super.dragBy(x, y);
        } else if (x != 0 || y != 0) {
            _size._width += x;
            _size._height += y;
            removeAllDrawingPrimitives();
            createPrimitives(_childModel, _editable);
            setFlags(getFlags());
            for (int i = 0; i < _connectors.size(); ++i) {
                Point2D.Float position = _resizeStart.scaleTo(getPosAndBounds().bounds(), _resizeConnectors.get(i));
                _connectors.get(i).setRelativePosition(position.x, position.y);
            }
        }
    }

    @Override
    public @Nullable EditAction endDrag() {
        if (_resizeStart == null) {
            return super.endDrag();
        }
        boolean isChanged = !_resizeStart.equals(getPosAndBounds());
        _resizeStart = null;
        return isChanged ? new ResizeStateAction(this) : null;
    }

    @NotNull Dimension2DFloat getSize() {
        return _size;
    }

    void setListHeight(float height) {
        _listHeight = height;
    }

    float getListHeight() {
        return _listHeight;
    }

    @Override
    public @NotNull Shape getConnectorShape() {
        return _connectorFrame.getShape();
    }
}
