package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionData;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.util.Geometry;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.MultiTargetEdgeVisual;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;
import com.bw.svg.SVGAttribute;
import com.bw.svg.SVGElement;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Visual to represent an FSM Transition.<br>
 * Transitions can have multiple targets, but only one source.
 */
public class TransitionVisual extends MultiTargetEdgeVisual {

    /**
     * Distance of the text to the source and the edge.
     */
    private static final float TEXT_DISTANCE = 5;

    /**
     * Distance of transitions to the state if they target their own source.
     */
    static final float SELF_TRANSITION_SIZE = 20;

    /**
     * The vertical space that is needed for an edge without text.
     */
    static final float EDGE_HEIGHT = 12;

    /**
     * A target in the shown model.
     *
     * @param index  Index of the target in the transition.
     * @param visual The state to connect.
     * @param inner  The real target if it is inside the connected state, otherwise null.
     */
    record Target(int index, @NotNull StateVisual visual, @Nullable StateVisual inner) {
    }

    private final @Nullable TransitionNode _transition;
    private final List<Integer> _targetIndices = new ArrayList<>();
    /**
     * The calculated paths, by the target connectors.
     */
    private final Map<ConnectorVisual, List<Point2D.Float>> _routes = new HashMap<>();
    /**
     * Lines of text at the source.
     */
    private final List<String> _text;

    /**
     * Creates a new Transition Visual.
     *
     * @param sourceState The source visual.
     * @param transition  The transition or null for start nodes without explicit transition.
     * @param targets     The list of targets.
     * @param text        The lines of text to show at the source.
     */
    TransitionVisual(@NotNull Visual sourceState, @Nullable TransitionNode transition, @NotNull List<Target> targets,
                     @NotNull List<String> text, @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(null, configuration, style);
        _transition = transition;
        _source = new ConnectorVisual(sourceState, configuration, style, VisualFlags.ALWAYS);
        _vPriority = 2;

        for (Target target : targets) {
            ConnectorVisual connector = new ConnectorVisual(target.visual(), configuration, style, VisualFlags.ALWAYS);
            connector.setTargetedParentChild(target.inner());
            addTarget(connector);
            _targetIndices.add(target.index());
        }

        _text = text;
    }

    /**
     * Gets the lines of text to show at a transition.
     */
    static @NotNull List<String> getText(@NotNull TransitionNode transition) {
        List<String> text = new ArrayList<>();
        TransitionData data = transition.getData();
        if (!data.events().isEmpty())
            text.add("[" + String.join("/", data.events()) + "]");
        if (data.condition() != null && !data.condition().isBlank())
            text.add("?" + data.condition());
        return text;
    }

    /**
     * Gets the shown transition.
     *
     * @return null for start nodes without explicit transition.
     */
    public @Nullable TransitionNode getTransition() {
        return _transition;
    }

    /**
     * Gets the index of the target in the transition. Not all targets have to be visible.
     *
     * @param connector The connector of the target.
     * @return -1 if the connector is not at a target of this transition.
     */
    public int getTargetIndex(@NotNull ConnectorVisual connector) {
        int index = getTargetConnectors().indexOf(connector);
        return index < 0 ? -1 : _targetIndices.get(index);
    }

    /**
     * Sets a calculated path to one of the targets. This is used to place the connectors, the points have to be added
     * to the edge.
     *
     * @param points The points between source and target.
     */
    void setRoute(@NotNull ConnectorVisual target, @NotNull List<Point2D.Float> points) {
        _routes.put(target, points);
    }

    /**
     * True if the path is defined by the file, false if it is calculated.
     */
    boolean hasStoredPath() {
        return getControlPoints().stream().anyMatch(point -> !point.isCalculated());
    }

    /**
     * True for calculated paths from a state to itself. They always follow the state, so there is no need to store them.
     */
    boolean isCalculatedLoop() {
        return !hasStoredPath() && getTargetVisuals().stream().allMatch(target -> target == getSourceVisual());
    }

    /**
     * Gets the points of the path that can be stored: the control points or, if there are none, the calculated ones.
     *
     * @return Empty for transitions with several targets.
     */
    @NotNull List<Point2D.Float> getPathPoints() {
        if (!getControlPoints().isEmpty()) {
            return getControlPoints().stream().map(Visual::getAbsolutePosition).toList();
        }
        return _transition != null && _transition.getData().targets().size() == 1
                ? _routes.getOrDefault(getTargetConnectors().getFirst(), List.of()) : List.of();
    }

    /**
     * Gets the point of the calculated path next to a connector.
     *
     * @return null if there is no such path.
     */
    @Nullable Point2D.Float getRoutePointAt(@NotNull ConnectorVisual connector) {
        if (connector != _source) {
            List<Point2D.Float> route = _routes.get(connector);
            return route == null ? null : route.getLast();
        }
        List<ConnectorVisual> targets = getTargetConnectors();
        List<Point2D.Float> route = targets.size() == 1 ? _routes.get(targets.getFirst()) : null;
        return route == null ? null : route.getFirst();
    }

    private float getTextWidth() {
        FontMetrics fm = _style.getFontMetrics();
        return (float) _text.stream().mapToDouble(fm::stringWidth).max().orElse(0);
    }

    /**
     * True if the edge goes up from the source.
     */
    boolean isUpward() {
        final List<ConnectorVisual> targets = getTargetConnectors();
        final Point2D.Float routePoint = getRoutePointAt(_source);
        final Point2D.Float target = routePoint != null ? routePoint : Geometry.averagePointFloat(
                targets.stream()
                        .map(c -> {
                            Point2D.Float pt = new Point2D.Float();
                            c.getControlPosition(pt);
                            return pt;
                        }), targets.size());
        final Point2D.Float source = new Point2D.Float();
        _source.getControlPosition(source);
        return target.y < source.y;
    }

    boolean hasText() {
        return !_text.isEmpty();
    }

    /**
     * Gets the vertical space that is needed at the source for text and edge.
     */
    float getNeededHeight() {
        return getNeededHeight(_text, _style);
    }

    static float getNeededHeight(@NotNull List<String> text, @NotNull DrawStyle style) {
        return text.isEmpty() ? EDGE_HEIGHT : text.size() * style.getFontMetrics().getHeight() + 2.5f * TEXT_DISTANCE;
    }

    /**
     * The place of the text at the source.
     *
     * @param side    The side of the source.
     * @param sourceY The start of the edge.
     * @param bounds  The bounds of all lines.
     */
    record TextPlace(@NotNull TextPlacement.Side side, float sourceY, @NotNull Rectangle2D.Float bounds) {
    }

    private @NotNull TextPlace createTextPlace(@NotNull TextPlacement.Side side, float sourceY, float x, float y) {
        return new TextPlace(side, sourceY, new Rectangle2D.Float(x, y, getTextWidth(),
                _text.size() * _style.getFontMetrics().getHeight()));
    }

    /**
     * Gets the position of the first line of text.
     */
    private @NotNull Point2D.Float getTextPosition() {
        // Other texts are possibly at the same place.
        Rectangle2D.Float bounds = ((StateVisual) _source.getParentVisual()).getTextBounds(this);
        return new Point2D.Float(bounds.x, bounds.y + _style.getFontMetrics().getAscent());
    }

    /**
     * Gets the best place for the text, regardless of others. It is outside the source, beside the edge.
     */
    @NotNull TextPlace getTextPlace() {
        final Point2D.Float source = new Point2D.Float();
        _source.getControlPosition(source);
        final StateVisual sourceState = (StateVisual) _source.getParentVisual();
        final Rectangle2D.Float state = sourceState.getPosAndBounds().bounds();

        var tc = getTargetConnectors();
        if (tc.stream().allMatch(c -> c.getParentVisual() == _source.getParentVisual())) {
            // Beside the loop
            return createTextPlace(TextPlacement.Side.RIGHT, source.y,
                    source.x + SELF_TRANSITION_SIZE + TEXT_DISTANCE, source.y);
        }
        final float above = source.y - TEXT_DISTANCE - _text.size() * _style.getFontMetrics().getHeight();
        final boolean isLeft = source.x <= state.x + 1;
        if (isLeft || source.x >= state.x + state.width - 1) {
            return createTextPlace(isLeft ? TextPlacement.Side.LEFT : TextPlacement.Side.RIGHT, source.y,
                    isLeft ? source.x - TEXT_DISTANCE - getTextWidth() : source.x + TEXT_DISTANCE,
                    // The edge goes in the direction of the target
                    isUpward() ? source.y + TEXT_DISTANCE : above);
        }
        final boolean isBottom = source.y > state.getCenterY();
        return createTextPlace(isBottom ? TextPlacement.Side.BOTTOM : TextPlacement.Side.TOP, source.y,
                source.x + TEXT_DISTANCE, isBottom ? source.y + TEXT_DISTANCE + sourceState.getListHeight() : above);
    }

    /**
     * Draws the transition.
     *
     * @param g2 The graphics context
     */
    @Override
    public void draw(@NotNull Graphics2D g2) {
        super.draw(g2);
        if (!_text.isEmpty()) {
            Point2D.Float position = getTextPosition();
            g2.setPaint(_style.getTextPaint());
            g2.setFont(_style.getFont());
            for (String line : _text) {
                g2.drawString(line, position.x, position.y);
                position.y += _style.getFontMetrics().getHeight();
            }
        }
    }

    @Override
    public void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2) {
        super.toSVG(sw, g2);
        if (!_text.isEmpty()) {
            Point2D.Float position = getTextPosition();
            for (String line : _text) {
                sw.startElement(SVGElement.text);
                sw.writeAttribute(SVGAttribute.X, position.x);
                sw.writeAttribute(SVGAttribute.Y, position.y);
                sw.startStyle();
                sw.writeAttribute(SVGAttribute.Stroke, (Paint) null);
                sw.writeAttribute(SVGAttribute.Fill, _style.getTextPaint());
                sw.writeFontFamily(_style.getFont());
                sw.writeAttribute(SVGAttribute.FontSize, _style.getFont().getSize2D());
                sw.startContent();
                sw.writeEscaped(line);
                sw.endElement();
                position.y += _style.getFontMetrics().getHeight();
            }
        }
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
        super.updateBounds(graphics);
        if (!_text.isEmpty()) {
            FontMetrics fm = _style.getFontMetrics();
            Point2D.Float position = getTextPosition();
            for (String line : _text) {
                _absoluteBounds.add(new Rectangle2D.Float(position.x, position.y - fm.getAscent(),
                        fm.stringWidth(line), fm.getHeight()));
                position.y += fm.getHeight();
            }
        }
    }
}
