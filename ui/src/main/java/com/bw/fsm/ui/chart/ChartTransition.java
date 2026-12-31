package com.bw.fsm.ui.chart;

import org.jetbrains.annotations.NotNull;

/**
 * A transition of a {@link StateChart} to one target. Transitions with several targets are split.
 *
 * @param id     Identifies the transition, the parts of a split transition have the same id.
 * @param source Name of the source state.
 * @param target Name of the target state.
 */
public record ChartTransition(@NotNull String id, @NotNull String source, @NotNull String target) {

    /**
     * Gets the id of a transition.
     *
     * @param index The index in the source state, also transitions without a target are counted.
     */
    public static @NotNull String getId(@NotNull String source, int index) {
        return source + "[" + index + "]";
    }
}
