package com.bw.fsm.ui.chart;

import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.view.CompactShape;
import com.bw.fsm.editor.view.FsmStyles;
import com.bw.fsm.editor.view.StateDrawing;
import com.bw.fsm.editor.view.StateInfo;
import com.bw.fsm.editor.view.StateShape;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.primitive.Circle;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;
import com.bw.layout.LayoutEdge;
import com.bw.layout.LayoutGraph;
import com.bw.layout.LayoutNode;
import com.bw.layout.LayoutPoint;
import com.bw.layout.StateLayouter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Font;
import java.awt.FontMetrics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Arranges a state chart and creates the visuals for it. All levels are shown at once.
 */
class ChartGraph {

    /**
     * The start dots have to fit between the border of a state and its children.
     */
    private static final int START_RADIUS = 4;
    private static final int START_DISTANCE = 15;

    private static final StateShape SHAPE = new CompactShape();

    private final LayoutGraph layout = new LayoutGraph();
    /**
     * Parents are always before their children.
     */
    private final Map<LayoutNode, ChartState> states = new LinkedHashMap<>();
    private final Map<LayoutEdge, ChartTransition> transitions = new LinkedHashMap<>();

    /**
     * @throws IllegalArgumentException If names are not unique or if a transition uses an unknown state.
     */
    ChartGraph(@NotNull StateChart chart, @NotNull Font font, @NotNull GraphConfiguration configuration) {
        addStates(chart.states(), null, FsmStyles.getFontMetrics(font), configuration);
        for (ChartTransition transition : chart.transitions()) {
            transitions.put(layout.addEdge(layout.getNode(transition.source()), layout.getNode(transition.target())),
                    transition);
        }
        new StateLayouter().layout(layout);
    }

    private void addStates(@NotNull List<ChartState> children, @Nullable LayoutNode parent, @NotNull FontMetrics metrics,
                           @NotNull GraphConfiguration configuration) {
        for (ChartState state : children) {
            Dimension2DFloat size = StateDrawing.getMinimumSize(getInfo(state), SHAPE, metrics, configuration);
            LayoutNode node = layout.addNode(state.name(), parent, (int) Math.ceil(size._width),
                    (int) Math.ceil(size._height));
            states.put(node, state);
            addStates(state.children(), node, metrics, configuration);
        }
    }

    private static @NotNull StateInfo getInfo(@NotNull ChartState state) {
        StateNode.Kind kind = switch (state.kind()) {
            case STATE -> StateNode.Kind.STATE;
            case PARALLEL -> StateNode.Kind.PARALLEL;
            case FINAL -> StateNode.Kind.FINAL;
            case HISTORY, DEEP_HISTORY -> StateNode.Kind.HISTORY;
        };
        return new StateInfo(state.name(), kind, state.kind() == ChartState.Kind.DEEP_HISTORY,
                !state.children().isEmpty());
    }

    /**
     * Creates the visuals.
     *
     * @param activeStates      Names of the highlighted states.
     * @param activeTransitions Ids of the highlighted transitions.
     */
    @NotNull VisualModel createModel(@NotNull GraphConfiguration configuration, @NotNull FsmStyles normal,
                                     @NotNull FsmStyles active, @NotNull Set<String> activeStates,
                                     @NotNull Set<String> activeTransitions) {
        VisualModel model = new VisualModel(null);
        states.forEach((node, state) -> model.addVisual(createState(node, state, configuration,
                activeStates.contains(state.name()) ? active : normal)));
        addStart(model, layout.getRoot(), configuration, normal);
        states.forEach((node, state) -> {
            // All children of parallel states are entered.
            if (state.kind() != ChartState.Kind.PARALLEL) {
                addStart(model, node, configuration, normal);
            }
        });
        // The active ones shall be on top of the others.
        for (boolean isActive : new boolean[]{false, true}) {
            transitions.forEach((edge, transition) -> {
                if (activeTransitions.contains(transition.id()) == isActive) {
                    model.addVisual(new TransitionVisual(transition, edge.getPoints(), configuration,
                            (isActive ? active : normal).edge()));
                }
            });
        }
        return model;
    }

    /**
     * Marks the initial state, this is the first child.
     */
    private static void addStart(@NotNull VisualModel model, @NotNull LayoutNode parent,
                                 @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        if (parent.getChildren().isEmpty()) {
            return;
        }
        LayoutNode initial = parent.getChildren().getFirst();
        int x = initial.getX() - START_DISTANCE;
        int y = initial.getY() + initial.getHeight() / 2;
        GenericPrimitiveVisual start = new GenericPrimitiveVisual(null, configuration, styles.start());
        Circle circle = new Circle(0, 0, START_RADIUS, configuration, styles.start(), VisualFlags.ALWAYS);
        circle.setFill(true);
        start.addDrawingPrimitive(circle);
        start.setAbsolutePosition(x, y, null);
        model.addVisual(start);
        model.addVisual(new TransitionVisual(null, List.of(new LayoutPoint(x + START_RADIUS, y),
                new LayoutPoint(initial.getX(), y)), configuration, styles.edge()));
    }

    private static @NotNull Visual createState(@NotNull LayoutNode node, @NotNull ChartState state,
                                               @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        GenericPrimitiveVisual visual = new GenericPrimitiveVisual(state, configuration, styles.stateOutline());
        visual.setAbsolutePosition(node.getX(), node.getY(), null);
        visual.setPreferredDimension(node.getWidth(), node.getHeight());
        StateDrawing.addTo(visual, getInfo(state), SHAPE, new Dimension2DFloat(node.getWidth(), node.getHeight()),
                configuration, styles);
        return visual;
    }
}
