package com.bw.graph.primitive;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.geom.Point2D;

/**
 * Provides a control point on a path.
 */
public interface PathControlPoint {

    /**
     * Get the absolute position.
     *
     * @param pt The Point to set.
     */
    void getControlPosition(@NotNull Point2D.Float pt);

    /**
     * Gets the direction a path has to have if it ends at this point.
     *
     * @return A vector with length 1 or null if the direction is not defined.
     */
    default @Nullable Point2D.Float getEndDirection() {
        return null;
    }

}
