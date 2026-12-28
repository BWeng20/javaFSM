package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Base fo visuals that encapsulate other visual.
 */
public abstract class VisualContainer extends Visual {
    /**
     * Create a new empty visual.
     *
     * @param id The identification. Can be null.
     */
    protected VisualContainer(@Nullable Object id, @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(id, configuration, style);
    }

    /**
     * Gets the associated sub-visuals of this container.
     * Remind that visuals can be associated to multiple other visuals.
     *
     * @return Collection of visuals.
     */
    public abstract @NotNull List<Visual> getVisuals();

    @Override
    public @NotNull Visual getVisualAt(float x, float y) {
        Visual match = this;
        int bestZ = -1;
        for (Visual v : getVisuals()) {
            if (v._vPriority >= bestZ && v.containsPoint(x, y)) {
                match = v;
                bestZ = v._vPriority;
            }
        }
        return match;
    }

}
