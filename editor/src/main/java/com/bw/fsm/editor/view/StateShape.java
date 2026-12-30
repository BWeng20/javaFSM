package com.bw.fsm.editor.view;

import com.bw.graph.GraphConfiguration;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.visual.GenericPrimitiveVisual;

import org.jetbrains.annotations.NotNull;

import java.awt.FontMetrics;

/**
 * The parts of a state that are drawn differently by the diagrams. All others are drawn by {@link StateDrawing}.
 */
public interface StateShape {

    /**
     * Gets the size that is needed for the name and the inner states, without the second frame of final states.
     */
    @NotNull Dimension2DFloat getContentSize(@NotNull StateInfo state, @NotNull FontMetrics metrics,
                                             @NotNull GraphConfiguration configuration);

    /**
     * Gets the distance between the frame and the name.
     */
    float getLabelDistance(@NotNull StateInfo state, @NotNull FontMetrics metrics);

    /**
     * Adds everything below the name.
     *
     * @param size          The size of the state.
     * @param frameDistance The distance of the innermost frame to the bounds of the state.
     */
    void addContent(@NotNull GenericPrimitiveVisual visual, @NotNull StateInfo state, @NotNull Dimension2DFloat size,
                    float frameDistance, @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles);
}
