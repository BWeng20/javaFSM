package com.bw.fsm.ui.chart;

import com.bw.graph.Alignment;
import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.primitive.Rectangle;
import com.bw.graph.primitive.Text;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.Visual;
import com.bw.graph.visual.VisualFlags;
import com.bw.layout.LayoutEdge;
import com.bw.layout.LayoutGraph;
import com.bw.layout.LayoutNode;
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

    private static final int TEXT_GAP = 10;
    private static final int MIN_WIDTH = 60;
    private static final int ARC_SIZE = 14;
    private static final int FINAL_FRAME_DISTANCE = 3;

    private final LayoutGraph layout = new LayoutGraph();
    /**
     * Parents are always before their children.
     */
    private final Map<LayoutNode, ChartState> states = new LinkedHashMap<>();
    private final Map<LayoutEdge, ChartTransition> transitions = new LinkedHashMap<>();

    /**
     * @throws IllegalArgumentException If names are not unique or if a transition uses an unknown state.
     */
    ChartGraph(@NotNull StateChart chart, @NotNull Font font) {
        addStates(chart.states(), null, ChartStyles.getFontMetrics(font));
        for (ChartTransition transition : chart.transitions()) {
            transitions.put(layout.addEdge(layout.getNode(transition.source()), layout.getNode(transition.target())),
                    transition);
        }
        new StateLayouter().layout(layout);
    }

    private void addStates(@NotNull List<ChartState> children, @Nullable LayoutNode parent, @NotNull FontMetrics metrics) {
        for (ChartState state : children) {
            int width = Math.max(MIN_WIDTH, metrics.stringWidth(getLabel(state)) + 2 * TEXT_GAP);
            int height = metrics.getHeight() + (state.children().isEmpty() ? 2 * TEXT_GAP : TEXT_GAP);
            LayoutNode node = layout.addNode(state.name(), parent, width, height);
            states.put(node, state);
            addStates(state.children(), node, metrics);
        }
    }

    private static @NotNull String getLabel(@NotNull ChartState state) {
        return state.kind() == ChartState.Kind.HISTORY ? "H " + state.name() : state.name();
    }

    /**
     * Creates the visuals.
     *
     * @param activeStates      Names of the highlighted states.
     * @param activeTransitions Ids of the highlighted transitions.
     */
    @NotNull VisualModel createModel(@NotNull GraphConfiguration configuration, @NotNull ChartStyles normal,
                                     @NotNull ChartStyles active, @NotNull Set<String> activeStates,
                                     @NotNull Set<String> activeTransitions) {
        VisualModel model = new VisualModel(null);
        states.forEach((node, state) -> model.addVisual(createState(node, state, configuration,
                (activeStates.contains(state.name()) ? active : normal).getStyle(state))));
        // The active ones shall be on top of the others.
        for (boolean isActive : new boolean[]{false, true}) {
            transitions.forEach((edge, transition) -> {
                if (activeTransitions.contains(transition.id()) == isActive) {
                    model.addVisual(new TransitionVisual(transition, edge.getPoints(), configuration,
                            (isActive ? active : normal).transition()));
                }
            });
        }
        return model;
    }

    private static @NotNull Visual createState(@NotNull LayoutNode node, @NotNull ChartState state,
                                               @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        GenericPrimitiveVisual visual = new GenericPrimitiveVisual(state, configuration, style);
        visual.setAbsolutePosition(node.getX(), node.getY(), null);
        visual.setPreferredDimension(node.getWidth(), node.getHeight());

        float arcSize = state.kind() == ChartState.Kind.HISTORY ? node.getHeight() : ARC_SIZE;
        Rectangle frame = new Rectangle(0, 0, node.getWidth(), node.getHeight(), arcSize, configuration, style,
                VisualFlags.ALWAYS);
        frame.setFill(true);
        visual.addDrawingPrimitive(frame);
        if (state.kind() == ChartState.Kind.FINAL) {
            final float d = FINAL_FRAME_DISTANCE;
            visual.addDrawingPrimitive(new Rectangle(d, d, node.getWidth() - 2 * d, node.getHeight() - 2 * d,
                    ARC_SIZE - d, configuration, style, VisualFlags.ALWAYS));
        }

        boolean isParent = !state.children().isEmpty();
        Text label = new Text(isParent ? TEXT_GAP : 0, isParent ? TEXT_GAP / 2f : TEXT_GAP, getLabel(state),
                configuration, style, VisualFlags.ALWAYS);
        label.setAlignment(isParent ? Alignment.Left : Alignment.Center);
        visual.addDrawingPrimitive(label);
        return visual;
    }
}
