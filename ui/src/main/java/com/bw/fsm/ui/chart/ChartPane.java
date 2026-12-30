package com.bw.fsm.ui.chart;

import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.GraphPane;
import com.bw.graph.visual.Visual;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Set;

/**
 * Shows a state chart that can't be changed. The states are arranged automatically.
 */
public class ChartPane extends GraphPane {

    private transient @Nullable ChartGraph graph;
    private transient Set<String> activeStates = Set.of();
    private transient Set<String> activeTransitions = Set.of();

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
        graph = chart == null ? null : new ChartGraph(chart, getFont());
        activeStates = Set.of();
        activeTransitions = Set.of();
        update();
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
            update();
        }
    }

    /**
     * Creates the chart again if fonts and colors have changed.
     */
    @Override
    public void updateUI() {
        super.updateUI();
        // Null if called by the super constructor.
        if (activeStates != null) {
            update();
        }
    }

    private void update() {
        setModel(graph == null ? null : graph.createModel(getGraphConfiguration(),
                ChartStyles.createNormal(getFont(), getForeground(), getBackground()),
                ChartStyles.createActive(getFont(), getForeground(), getBackground()),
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
