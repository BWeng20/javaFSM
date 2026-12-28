package com.bw.fsm.ui.chart;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * An FSM, reduced to the parts that are shown.
 *
 * @param states      The top-level states, the initial state is the first one.
 * @param transitions All transitions with a target.
 */
public record StateChart(@NotNull List<ChartState> states, @NotNull List<ChartTransition> transitions) {
}
