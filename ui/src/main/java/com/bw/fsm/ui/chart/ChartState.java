package com.bw.fsm.ui.chart;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * A state of a {@link StateChart}.
 *
 * @param name     Unique name.
 * @param kind     Type of the state.
 * @param children Direct children, the initial state is the first one.
 */
public record ChartState(@NotNull String name, @NotNull Kind kind, @NotNull List<ChartState> children) {

    public enum Kind {
        STATE,
        PARALLEL,
        FINAL,
        /**
         * Shallow history.
         */
        HISTORY,
        DEEP_HISTORY
    }

    /**
     * Checks if the state has the name or contains a state with it.
     */
    public boolean contains(@NotNull String otherName) {
        return name.equals(otherName) || children.stream().anyMatch(child -> child.contains(otherName));
    }
}
