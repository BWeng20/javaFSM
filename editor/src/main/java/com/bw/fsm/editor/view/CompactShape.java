package com.bw.fsm.editor.view;

import com.bw.graph.GraphConfiguration;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.visual.GenericPrimitiveVisual;

import org.jetbrains.annotations.NotNull;

import java.awt.FontMetrics;

/**
 * Shows only the name. Used by diagrams that show all levels at once, there the inner states are separate visuals.
 */
public final class CompactShape implements StateShape {

    private static final int TEXT_GAP = 10;
    private static final int MIN_WIDTH = 60;

    /**
     * If there are inner states, they are placed below this size.
     */
    @Override
    public @NotNull Dimension2DFloat getContentSize(@NotNull StateInfo state, @NotNull FontMetrics metrics,
                                                    @NotNull GraphConfiguration configuration) {
        return new Dimension2DFloat(Math.max(MIN_WIDTH, metrics.stringWidth(state.getLabel()) + 2 * TEXT_GAP),
                metrics.getHeight() + (state.hasChildren() ? TEXT_GAP : 2 * TEXT_GAP));
    }

    @Override
    public float getLabelDistance(@NotNull StateInfo state, @NotNull FontMetrics metrics) {
        return state.hasChildren() ? TEXT_GAP / 2f : TEXT_GAP;
    }

    @Override
    public void addContent(@NotNull GenericPrimitiveVisual visual, @NotNull StateInfo state,
                           @NotNull Dimension2DFloat size, float frameDistance,
                           @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        // Only the name is shown.
    }
}
