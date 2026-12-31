package com.bw.fsm.ui.chart;

import com.bw.fsm.editor.view.FsmStyles;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.visual.Visual;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.util.Collection;
import java.util.Set;

/**
 * Shows a state chart that can't be changed. The states are arranged automatically.
 */
public class ChartPane extends GraphPane {

    private transient @Nullable ChartGraph graph;
    private transient Set<String> activeStates = Set.of();
    private transient Set<String> activeTransitions = Set.of();
    private @Nullable Color activeColor;

    public ChartPane() {
        super(new GraphConfiguration());
        setOpaque(true);
    }

    /**
     * Shows another chart. Nothing is active after that.
     *
     * @param chart The chart or null for none.
     * @throws IllegalArgumentException If names are not unique or if a transition uses an unknown state.
     */
    public void setChart(@Nullable StateChart chart) {
        graph = chart == null ? null : new ChartGraph(chart, getFont(), getGraphConfiguration());
        activeStates = Set.of();
        activeTransitions = Set.of();
        refresh();
        setViewPosition(null);
    }

    /**
     * Highlights states and transitions, all others are shown as normal. Unknown ones are ignored.
     *
     * @param stateNames    Names of the active states.
     * @param transitionIds Ids of the active transitions.
     */
    public void setActive(@NotNull Collection<String> stateNames, @NotNull Collection<String> transitionIds) {
        Set<String> newStates = Set.copyOf(stateNames);
        Set<String> newTransitions = Set.copyOf(transitionIds);
        if (!newStates.equals(activeStates) || !newTransitions.equals(activeTransitions)) {
            activeStates = newStates;
            activeTransitions = newTransitions;
            refresh();
        }
    }

    /**
     * Sets the color of active states and transitions.
     *
     * @param color The color or null for a default that fits to the background.
     */
    public void setActiveColor(@Nullable Color color) {
        activeColor = color;
        refresh();
    }

    /**
     * Creates the chart again if fonts and colors have changed.
     */
    @Override
    public void updateUI() {
        super.updateUI();
        // Null if called by the super constructor.
        if (activeStates != null) {
            refresh();
        }
    }

    /**
     * Has to be called if the colors or the configuration were changed.
     */
    public void refresh() {
        setModel(graph == null ? null : graph.createModel(getGraphConfiguration(),
                FsmStyles.create(getFont(), getForeground(), getBackground()),
                FsmStyles.createActive(getFont(), getForeground(), getBackground(), activeColor),
                activeStates, activeTransitions));
        revalidate();
    }

    /**
     * Without visuals below the mouse, nothing can be selected or moved.
     */
    @Override
    protected @Nullable Visual getVisualAt(float x, float y) {
        return null;
    }
}
