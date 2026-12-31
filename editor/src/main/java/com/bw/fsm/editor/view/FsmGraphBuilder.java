package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.primitive.PathControlPoint;
import com.bw.graph.util.InsetsFloat;
import com.bw.graph.visual.ConnectorVisual;
import com.bw.graph.visual.PathControlVisual;
import com.bw.graph.visual.SingleTargetEdgeVisual;
import com.bw.graph.visual.Visual;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Builder to create Graph visuals from an SCXML document.<br>
 * Each state with inner states has its own model.
 */
public class FsmGraphBuilder {

    private static final float GAP_Y = 40;

    /**
     * Distance between the list of transitions and a loop at the same state.
     */
    private static final float LIST_LOOP_DISTANCE = 5;

    private final ScxmlDocument _document;
    private final FsmGraphConfiguration _configuration;
    private final FsmStyles _styles;
    /**
     * For everything that belongs to included files.
     */
    private final FsmStyles _includedStyles;
    private final boolean _editable;
    private final @Nullable ActiveElements _active;
    private final float _fh;

    private final Map<StateNode, StateVisual> _stateVisuals = new HashMap<>();
    private final Map<StateNode, VisualModel> _models = new HashMap<>();

    /**
     * Creates the visuals of a document.
     *
     * @param editable True if the visuals shall have editors.
     */
    public FsmGraphBuilder(@NotNull ScxmlDocument document, @NotNull FsmGraphConfiguration configuration,
                           @NotNull FsmStyles styles, boolean editable) {
        this(document, configuration, styles, editable, null);
    }

    /**
     * Creates the visuals of a document with highlighted elements.
     *
     * @param active The highlighted elements or null.
     */
    FsmGraphBuilder(@NotNull ScxmlDocument document, @NotNull FsmGraphConfiguration configuration,
                    @NotNull FsmStyles styles, boolean editable, @Nullable ActiveElements active) {
        _document = document;
        _configuration = configuration;
        _styles = styles;
        _includedStyles = styles.withForeground(Color.GRAY);
        _editable = editable;
        _active = active;
        _fh = styles.stateOutline().getFontMetrics().getHeight();
        _configuration._innerModelBoxInsets = new InsetsFloat(_fh * 2.5f, _fh, _fh, _fh);
        createModel(document.getRoot());
    }

    /**
     * Gets the model with the inner states.
     *
     * @return null if the state has no inner states. The document itself always has a model.
     */
    public @Nullable VisualModel getModel(@NotNull StateNode state) {
        return _models.get(state);
    }

    /**
     * Gets the visual of a state. The document itself has none.
     */
    public @Nullable StateVisual getVisual(@NotNull StateNode state) {
        return _stateVisuals.get(state);
    }

    /**
     * Shows the inner states of a state.
     */
    void show(@NotNull GraphPane pane, @NotNull StateNode level) {
        List<StateNode> parents = new ArrayList<>();
        for (StateNode node = level; node.getParent() != null; node = node.getParent()) {
            parents.addFirst(node);
        }
        pane.setModel(getModel(_document.getRoot()));
        parents.forEach(parent -> pane.enter(getVisual(parent)));
    }

    private @NotNull FsmStyles getStyles(@NotNull StateNode state) {
        if (_active != null && _active.states().contains(state)) {
            return _active.styles();
        }
        return state.isIncluded() ? _includedStyles : _styles;
    }

    private @NotNull FsmStyles getStyles(@Nullable TransitionNode transition) {
        if (_active != null && transition != null && _active.transitions().contains(transition)) {
            return _active.styles();
        }
        return transition != null && transition.isIncluded() ? _includedStyles : _styles;
    }

    private @NotNull VisualModel createModel(@NotNull StateNode parent) {
        VisualModel model = new VisualModel(parent.getDisplayName());
        _models.put(parent, model);
        LevelLayout layout = createStates(parent, model);
        for (StateNode state : parent.getChildren()) {
            createTransitions(parent, state, layout, model);
        }
        // The initial state of a fragment is defined by the file that includes it.
        if (!parent.getChildren().isEmpty() && !parent.isFragment()) {
            createStart(parent, model);
        }
        for (StateNode state : parent.getChildren()) {
            StateVisual visual = _stateVisuals.get(state);
            visual.placeConnectors(model.getEdgesAt(visual));
        }
        parent.getChildren().forEach(state -> _stateVisuals.get(state).alignConnectors());
        return model;
    }

    private @NotNull LevelLayout createStates(@NotNull StateNode parent, @NotNull VisualModel model) {
        // The order in the document decides which one is in front.
        for (StateNode state : parent.getChildren()) {
            VisualModel childModel = state.getChildren().isEmpty() ? null : createModel(state);
            boolean isEditable = _editable && !state.isIncluded();
            StateVisual visual = new StateVisual(state, childModel, 0, 0, _configuration,
                    getStyles(state), isEditable);
            visual.setListHeight(getListHeight(parent, state));
            if (isEditable && !ScxmlDocument.getContentElements(state).isEmpty()) {
                visual.setEditor(new ContentEditor(_document, state));
            }
            _stateVisuals.put(state, visual);
            model.addVisual(visual);
        }
        return arrangeStates(parent);
    }

    /**
     * Places the states without a stored position below the others.
     */
    private @NotNull LevelLayout arrangeStates(@NotNull StateNode parent) {
        float firstY = _fh;
        for (StateNode state : parent.getChildren()) {
            PosAndBounds stored = state.getPosition();
            if (stored != null) {
                firstY = Math.max(firstY, stored.position().y + _stateVisuals.get(state).getSize()._height
                        + getListHeight(parent, state) + GAP_Y);
            }
        }
        // The layout starts with the first ones.
        Set<StateNode> states = new LinkedHashSet<>(getStartStates(parent));
        states.addAll(parent.getChildren());
        states.removeIf(state -> state.getPosition() != null);

        LevelLayout layout = arrangeStates(parent, states, firstY);
        // The sides of the transitions are known now.
        return enlargeStates(parent, states, layout) ? arrangeStates(parent, states, firstY) : layout;
    }

    /**
     * Enlarges states without stored size, if their transitions need more space.
     *
     * @return False if nothing was changed.
     */
    private boolean enlargeStates(@NotNull StateNode parent, @NotNull Set<StateNode> states, @NotNull LevelLayout layout) {
        Map<StateVisual, Map<TextPlacement.Side, Float>> needed = new HashMap<>();
        for (StateNode state : parent.getChildren()) {
            StateVisual source = _stateVisuals.get(state);
            for (TransitionNode transition : state.getTransitions()) {
                List<TransitionVisual.Target> targets = getTargets(parent, transition.getData().targets()).stream()
                        // Loops have a fixed place
                        .filter(target -> target.visual() != source).toList();
                for (TransitionVisual.Target target : targets) {
                    List<Point2D.Float> route = layout.getRoute(transition, target.index());
                    addNeededHeight(needed, target.visual(),
                            route.isEmpty() ? getCenter(source) : getPoint(route.getLast()), TransitionVisual.EDGE_HEIGHT);
                    if (target == targets.getFirst()) {
                        addNeededHeight(needed, source,
                                route.isEmpty() ? getCenter(target.visual()) : getPoint(route.getFirst()),
                                TransitionVisual.getNeededHeight(getText(parent, transition), _styles.edge()));
                    }
                }
            }
        }
        boolean isEnlarged = false;
        for (StateNode state : states) {
            Map<TextPlacement.Side, Float> sides = needed.getOrDefault(_stateVisuals.get(state), Map.of());
            float height = (float) sides.entrySet().stream().filter(entry -> entry.getKey().isVertical())
                    .mapToDouble(Map.Entry::getValue).max().orElse(0);
            isEnlarged |= _stateVisuals.get(state).enlargeFor(height);
        }
        return isEnlarged;
    }

    private static void addNeededHeight(@NotNull Map<StateVisual, Map<TextPlacement.Side, Float>> needed,
                                        @NotNull StateVisual state, @NotNull Point2D.Double other, float height) {
        needed.computeIfAbsent(state, key -> new EnumMap<>(TextPlacement.Side.class))
                .merge(state.getSide(other), height, Float::sum);
    }

    private static @NotNull Point2D.Double getPoint(@NotNull Point2D.Float point) {
        return new Point2D.Double(point.x, point.y);
    }

    private static @NotNull Point2D.Double getCenter(@NotNull StateVisual state) {
        Rectangle2D.Float bounds = state.getPosAndBounds().bounds();
        return new Point2D.Double(bounds.getCenterX(), bounds.getCenterY());
    }

    private @NotNull LevelLayout arrangeStates(@NotNull StateNode parent, @NotNull Set<StateNode> states, float firstY) {
        LevelLayout layout = new LevelLayout();
        for (StateNode state : states) {
            StateVisual visual = _stateVisuals.get(state);
            layout.addState(visual, Math.max(visual.getSize()._width, getListWidth(parent, state)),
                    visual.getSize()._height + visual.getListHeight());
        }
        for (StateNode state : states) {
            for (TransitionNode transition : state.getTransitions()) {
                getTargets(parent, transition.getData().targets()).forEach(target ->
                        layout.addTransition(transition, target.index(), _stateVisuals.get(state), target.visual()));
            }
        }
        // The start node is on the left side of the states
        layout.arrange(3.5f * _fh, firstY, getTextWidth(parent, states));
        return layout;
    }

    /**
     * Gets the space that is needed between two columns of states for the texts of the transitions.
     */
    private float getTextWidth(@NotNull StateNode parent, @NotNull Set<StateNode> states) {
        float width = getMaxTextWidth(parent, states) + _fh;
        // With transitions in both directions, the texts are at both sides of the space.
        for (StateNode state : states) {
            for (StateNode target : getTargetStates(parent, state)) {
                if (target != state && states.contains(target) && getTargetStates(parent, target).contains(state)) {
                    width = Math.max(width, getMaxTextWidth(parent, List.of(state))
                            + getMaxTextWidth(parent, List.of(target)) + 2 * _fh);
                }
            }
        }
        return width;
    }

    private @NotNull Set<StateNode> getTargetStates(@NotNull StateNode parent, @NotNull StateNode state) {
        Set<StateNode> targets = new LinkedHashSet<>();
        state.getTransitions().forEach(transition ->
                targets.addAll(getVisibleStates(parent, transition.getData().targets())));
        return targets;
    }

    private float getMaxTextWidth(@NotNull StateNode parent, @NotNull Collection<StateNode> states) {
        FontMetrics fm = _styles.edge().getFontMetrics();
        return (float) states.stream()
                .flatMap(state -> state.getTransitions().stream())
                .filter(transition -> !isListed(parent, transition))
                .flatMap(transition -> getText(parent, transition).stream())
                .mapToDouble(fm::stringWidth).max().orElse(0);
    }

    private @NotNull List<StateNode> getVisibleStates(@NotNull StateNode parent, @NotNull List<String> ids) {
        return ids.stream().map(id -> parent.getChildWith(_document.getState(id))).filter(Objects::nonNull).toList();
    }

    /**
     * Checks if a transition has no target in the shown diagram. These transitions are listed below their source.
     */
    private boolean isListed(@NotNull StateNode parent, @NotNull TransitionNode transition) {
        return getVisibleStates(parent, transition.getData().targets()).isEmpty();
    }

    /**
     * Gets the lines of text of a transition, including the targets that are not part of the shown diagram.
     */
    private @NotNull List<String> getText(@NotNull StateNode parent, @NotNull TransitionNode transition) {
        List<String> text = new ArrayList<>(TransitionVisual.getText(transition));
        List<String> outside = transition.getData().targets().stream()
                .filter(id -> parent.getChildWith(_document.getState(id)) == null).toList();
        if (!outside.isEmpty()) {
            text.add("→ " + String.join(" ", outside));
        }
        return text;
    }

    private @NotNull String getListText(@NotNull StateNode parent, @NotNull TransitionNode transition) {
        List<String> text = getText(parent, transition);
        return text.isEmpty() ? "(empty)" : String.join(" ", text);
    }

    private float getListWidth(@NotNull StateNode parent, @NotNull StateNode state) {
        return (float) state.getTransitions().stream().filter(transition -> isListed(parent, transition))
                .mapToDouble(transition -> TransitionRowVisual.getWidth(getListText(parent, transition), _styles))
                .max().orElse(0);
    }

    /**
     * Gets the height of the list of transitions, including the distance to the state.
     */
    private float getListHeight(@NotNull StateNode parent, @NotNull StateNode state) {
        long count = state.getTransitions().stream().filter(transition -> isListed(parent, transition)).count();
        return count == 0 ? 0 : getListDistance(parent, state) + count * TransitionRowVisual.getHeight(_styles);
    }

    /**
     * The list has to start below the loops at the lower right corner.
     */
    private float getListDistance(@NotNull StateNode parent, @NotNull StateNode state) {
        boolean hasLoop = state.getTransitions().stream().anyMatch(transition ->
                getVisibleStates(parent, transition.getData().targets()).equals(List.of(state)));
        return hasLoop ? TransitionVisual.SELF_TRANSITION_SIZE * 1.25f + LIST_LOOP_DISTANCE : 0;
    }

    /**
     * Gets the inner states that are entered with the parent.
     */
    private @NotNull List<StateNode> getStartStates(@NotNull StateNode parent) {
        if (parent.getInitial() != null) {
            return getVisibleStates(parent, parent.getInitial().getData().targets());
        } else if (!parent.getInitialIds().isEmpty()) {
            return getVisibleStates(parent, parent.getInitialIds());
        }
        return getDefaultStates(parent);
    }

    /**
     * The first state, or all inner states of a parallel one.
     */
    private static @NotNull List<StateNode> getDefaultStates(@NotNull StateNode parent) {
        List<StateNode> states = parent.getChildren().stream()
                .filter(state -> state.getKind() != StateNode.Kind.HISTORY).toList();
        return parent.getKind() == StateNode.Kind.PARALLEL || states.isEmpty() ? states : states.subList(0, 1);
    }

    /**
     * Finds the target that is visible in the model of a state.
     *
     * @return null if the target is outside of the state.
     */
    private @Nullable TransitionVisual.Target getTarget(@NotNull StateNode parent, int index, @Nullable StateNode target) {
        StateNode visible = parent.getChildWith(target);
        return visible == null ? null : new TransitionVisual.Target(index, _stateVisuals.get(visible),
                visible == target ? null : _stateVisuals.get(target));
    }

    private @NotNull List<TransitionVisual.Target> getTargets(@NotNull StateNode parent, @NotNull List<String> ids) {
        List<TransitionVisual.Target> targets = new ArrayList<>();
        for (int i = 0; i < ids.size(); ++i) {
            TransitionVisual.Target target = getTarget(parent, i, _document.getState(ids.get(i)));
            if (target != null) {
                targets.add(target);
            }
        }
        return targets;
    }

    private void createTransitions(@NotNull StateNode parent, @NotNull StateNode state, @NotNull LevelLayout layout,
                                   @NotNull VisualModel model) {
        StateVisual source = _stateVisuals.get(state);
        int selfTransitions = 0;
        float listDistance = getListDistance(parent, state);
        for (TransitionNode transition : state.getTransitions()) {
            if (isListed(parent, transition)) {
                TransitionRowVisual row = new TransitionRowVisual(source, transition, getListText(parent, transition),
                        listDistance, _configuration, getStyles(transition));
                if (_editable && !transition.isIncluded()) {
                    row.setEditor(new TransitionEditor(transition, _document));
                }
                model.addVisual(row);
                listDistance += TransitionRowVisual.getHeight(_styles);
            } else {
                List<TransitionVisual.Target> targets = getTargets(parent, transition.getData().targets());
                TransitionVisual visual = createEdge(source, transition, targets, getText(parent, transition), model);
                if (transition.getControlPoints().isEmpty()) {
                    for (ConnectorVisual connector : visual.getTargetConnectors()) {
                        setRoute(visual, connector, layout.getRoute(transition, visual.getTargetIndex(connector)));
                    }
                }
                if (targets.size() == 1 && targets.getFirst().visual() == source) {
                    setSelfTransitionPath(visual, source, ++selfTransitions);
                }
            }
        }
    }

    private @NotNull TransitionVisual createEdge(@NotNull Visual source, @Nullable TransitionNode transition,
                                                 @NotNull List<TransitionVisual.Target> targets,
                                                 @NotNull List<String> text, @NotNull VisualModel model) {
        boolean isIncluded = transition != null && transition.isIncluded();
        TransitionVisual visual = new TransitionVisual(source, transition, targets, text, _configuration,
                getStyles(transition).edge());
        if (transition != null) {
            setStoredLayout(visual, transition);
            if (_editable && !isIncluded && transition != transition.getSource().getInitial()) {
                visual.setEditor(new TransitionEditor(transition, _document));
            }
        }
        model.addVisual(visual);
        if (source instanceof StateVisual) {
            model.addVisual(visual.getSourceConnector());
        }
        visual.getTargetConnectors().forEach(model::addVisual);
        return visual;
    }

    private void setStoredLayout(@NotNull TransitionVisual visual, @NotNull TransitionNode transition) {
        Point2D.Float sourcePosition = transition.getSourcePosition();
        if (sourcePosition != null && visual.getSourceVisual() instanceof StateVisual source) {
            Point2D.Float position = source.fromStored(sourcePosition);
            visual.getSourceConnector().setRelativePosition(position.x, position.y);
        }
        List<Point2D.Float> targetPositions = transition.getTargetPositions();
        if (!targetPositions.isEmpty()) {
            for (ConnectorVisual connector : visual.getTargetConnectors()) {
                Point2D.Float position = ((StateVisual) connector.getParentVisual())
                        .fromStored(targetPositions.get(visual.getTargetIndex(connector)));
                connector.setRelativePosition(position.x, position.y);
            }
        }
        // With several targets, it is not defined to which one the points belong.
        if (transition.getData().targets().size() == 1) {
            SingleTargetEdgeVisual edge = visual.getEdges().getFirst();
            for (Point2D.Float point : transition.getControlPoints()) {
                // Filled, in contrast to the calculated ones
                PathControlVisual control = new PathControlVisual(_configuration, _styles.start());
                control.setAbsolutePosition(point, null);
                edge.addControlPoint(control);
            }
        }
    }

    /**
     * Sets a calculated path.
     */
    private void setRoute(@NotNull TransitionVisual visual, @NotNull ConnectorVisual target,
                          @NotNull List<Point2D.Float> points) {
        if (!points.isEmpty()) {
            visual.setRoute(target, points);
            for (Point2D.Float point : points) {
                addCalculatedPoint(visual, target.getEdgeVisual(), position -> position.setLocation(point));
            }
        }
    }

    /**
     * Adds a point that is not stored. The user can only move it, if it is possible to store it.
     */
    private void addCalculatedPoint(@NotNull TransitionVisual visual, @NotNull SingleTargetEdgeVisual edge,
                                    @NotNull PathControlPoint point) {
        TransitionNode transition = visual.getTransition();
        if (_editable && transition != null && !transition.isIncluded() && transition.getData().targets().size() == 1) {
            edge.addControlPoint(new PathControlVisual(_configuration, _styles.edge(), point));
        } else {
            edge.addPathPoint(point);
        }
    }

    /**
     * Draws a loop, by default at the lower right corner. Without that, the transition would cross its own state.
     */
    private void setSelfTransitionPath(@NotNull TransitionVisual visual, @NotNull StateVisual state, int number) {
        SingleTargetEdgeVisual edge = visual.getEdges().getFirst();
        ConnectorVisual source = edge.getSourceConnector();
        ConnectorVisual target = edge.getTargetConnectors().getFirst();
        final float size = TransitionVisual.SELF_TRANSITION_SIZE;
        final float width = state.getSize()._width;
        final float height = state.getSize()._height;
        final float inset = Math.min(size * number, Math.min(width, height) / 2);
        final boolean isDefault = source.getRelativePosition() == null && target.getRelativePosition() == null;
        if (source.getRelativePosition() == null) {
            source.setRelativePosition(width, height - inset);
        }
        if (target.getRelativePosition() == null) {
            target.setRelativePosition(width - inset, height);
        }
        if (visual.hasStoredPath()) {
            return;
        }
        if (isDefault) {
            addCalculatedPoint(visual, edge, getPointAt(state, width + size, height + size / 4));
            addCalculatedPoint(visual, edge, getPointAt(state, width - inset, height + size * 1.25f));
        } else {
            addCalculatedPoint(visual, edge, getPointBeside(source));
            addCalculatedPoint(visual, edge, getPointBeside(target));
        }
    }

    /**
     * Gets the point of a loop outside of the state, beside a moved connector.
     */
    private static @NotNull PathControlPoint getPointBeside(@NotNull ConnectorVisual connector) {
        return point -> {
            connector.getControlPosition(point);
            Point2D.Float direction = connector.getEndDirection();
            point.x -= direction.x * TransitionVisual.SELF_TRANSITION_SIZE;
            point.y -= direction.y * TransitionVisual.SELF_TRANSITION_SIZE;
        };
    }

    private static @NotNull PathControlPoint getPointAt(@NotNull StateVisual state, float x, float y) {
        return point -> {
            state.getAbsolutePosition(point);
            point.x += x;
            point.y += y;
        };
    }

    private void createStart(@NotNull StateNode parent, @NotNull VisualModel model) {
        TransitionNode transition = parent.getInitial();
        List<TransitionVisual.Target> targets;
        if (transition != null) {
            targets = getTargets(parent, transition.getData().targets());
        } else if (!parent.getInitialIds().isEmpty()) {
            targets = getTargets(parent, parent.getInitialIds());
        } else {
            targets = getDefaultStates(parent).stream()
                    .map(state -> new TransitionVisual.Target(0, _stateVisuals.get(state), null)).toList();
        }
        if (!targets.isEmpty()) {
            // Beside the first state, if this was arranged automatically.
            StateVisual first = targets.getFirst().visual();
            float y = first.getState().getPosition() == null
                    ? first.getAbsolutePosition().y + first.getSize()._height / 2 : _fh;
            // With a small gap to the border of the diagram
            StartVisual start = new StartVisual(parent, _fh, y, _fh / 2, _configuration, _styles.start());
            model.addVisual(start);
            TransitionVisual visual = createEdge(start, transition, targets, List.of(), model);
            if (!visual.hasStoredPath()) {
                for (ConnectorVisual connector : visual.getTargetConnectors()) {
                    StateVisual target = (StateVisual) connector.getParentVisual();
                    setRoute(visual, connector, StartRoute.getPoints(start.getAbsolutePosition(), getBox(parent, target),
                            parent.getChildren().stream().map(_stateVisuals::get).filter(state -> state != target)
                                    .map(state -> getBox(parent, state)).toList()));
                }
            }
        }
    }

    /**
     * Gets the bounds of a state, including the list of transitions below it.
     */
    private @NotNull Rectangle2D.Float getBox(@NotNull StateNode parent, @NotNull StateVisual state) {
        Rectangle2D.Float bounds = state.getPosAndBounds().bounds();
        return new Rectangle2D.Float(bounds.x, bounds.y, Math.max(bounds.width, getListWidth(parent, state.getState())),
                bounds.height + state.getListHeight());
    }
}
