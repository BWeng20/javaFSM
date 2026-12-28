package com.bw.layout;

import java.util.Collections;
import java.util.List;

/**
 * A directed connection between two nodes.
 */
public final class LayoutEdge {

    private final LayoutNode from;
    private final LayoutNode to;

    /**
     * Position in the graph, used to get a defined order.
     */
    final int index;

    List<LayoutPoint> points = Collections.emptyList();
    List<LayoutPoint> waypoints = Collections.emptyList();

    LayoutEdge(LayoutNode from, LayoutNode to, int index) {
        this.from = from;
        this.to = to;
        this.index = index;
    }

    /**
     * Gets the node where the edge starts.
     */
    public LayoutNode getFrom() {
        return from;
    }

    /**
     * Gets the node where the edge ends.
     */
    public LayoutNode getTo() {
        return to;
    }

    /**
     * Gets the points of the line, from the border of the first node to the border of the second one.
     */
    public List<LayoutPoint> getPoints() {
        return Collections.unmodifiableList(points);
    }

    /**
     * Gets the points of the line where it passes the rows between its nodes. Applications that calculate the ends of
     * the line on their own have to use at least these points to avoid other nodes.
     *
     * @return The points in the direction of the edge. Empty if there is no row in between, also for edges that don't
     * connect children of the same node.
     */
    public List<LayoutPoint> getWaypoints() {
        return Collections.unmodifiableList(waypoints);
    }

    @Override
    public String toString() {
        return from.getId() + " -> " + to.getId() + " " + points;
    }
}
