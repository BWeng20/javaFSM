package com.bw.fsm.ui.chart;

import java.util.List;

/**
 * A state of a {@link StateChart}.
 *
 * @param name     Unique name.
 * @param kind     Type of the state.
 * @param children Direct children, the initial state is the first one.
 */
public record ChartState(String name, Kind kind, List<ChartState> children) {

    public enum Kind {
        STATE,
        PARALLEL,
        FINAL,
        /**
         * Shallow or deep history.
         */
        HISTORY
    }

    /**
     * Checks if the state has the name or contains a state with it.
     */
    public boolean contains(String otherName) {
        return name.equals(otherName) || children.stream().anyMatch(child -> child.contains(otherName));
    }
}
