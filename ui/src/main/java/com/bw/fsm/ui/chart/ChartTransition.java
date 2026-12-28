package com.bw.fsm.ui.chart;

/**
 * A transition of a {@link StateChart} to one target. Transitions with several targets are split.
 *
 * @param id     Identifies the transition, the parts of a split transition have the same id.
 * @param source Name of the source state.
 * @param target Name of the target state.
 */
public record ChartTransition(String id, String source, String target) {
}
