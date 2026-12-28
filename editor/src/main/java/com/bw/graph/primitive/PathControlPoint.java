package com.bw.graph.primitive;

import org.jetbrains.annotations.NotNull;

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

}
