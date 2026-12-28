package com.bw.fsm.ui.chart;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.Path;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.VisualFlags;
import com.bw.jStateLayout.LayoutPoint;

import java.awt.Graphics2D;
import java.util.List;

/**
 * A transition with a fixed path.
 */
class TransitionVisual extends GenericPrimitiveVisual {

    private final StraightPath path;

    TransitionVisual(ChartTransition transition, List<LayoutPoint> points, GraphConfiguration configuration,
                     DrawStyle style) {
        super(transition, configuration, style);
        path = new StraightPath(configuration, style);
        for (LayoutPoint point : points) {
            path.addPoint(position -> position.setLocation(point.x(), point.y()));
        }
        addDrawingPrimitive(path);
    }

    /**
     * The points of the path are absolute.
     */
    @Override
    protected void updateBounds(Graphics2D graphics) {
        _absoluteBounds.setRect(path.getAbsoluteBounds());
    }

    private static final class StraightPath extends Path {
        StraightPath(GraphConfiguration configuration, DrawStyle style) {
            super(configuration, style, VisualFlags.ALWAYS);
            _mode = Mode.Straight;
        }
    }
}
