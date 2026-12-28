package com.bw.layout;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calculates the lines of the edges after all nodes have their final position.<br>
 * Edges between nodes of the same level never touch other nodes. Edges that cross the border of a node are currently
 * drawn straight to the border and possibly pass other nodes inside.
 */
final class EdgeRouter {

    private final LayoutOptions options;

    /**
     * End of an edge at the top or bottom of a node.
     */
    private static final class Port {
        final LayoutNode node;
        final LayoutEdge edge;
        double x;

        Port(@NotNull LayoutNode node, @NotNull LayoutEdge edge, double x) {
            this.node = node;
            this.edge = edge;
            this.x = x;
        }
    }

    /**
     * All ends at one side of the nodes.
     */
    private static final class Side {
        final Map<LayoutNode, List<Port>> ports = new LinkedHashMap<>();

        @NotNull Port add(@NotNull LayoutNode node, @NotNull LayoutEdge edge, double x) {
            Port port = new Port(node, edge, x);
            ports.computeIfAbsent(node, key -> new ArrayList<>()).add(port);
            return port;
        }
    }

    EdgeRouter(@NotNull LayoutOptions options) {
        this.options = options;
    }

    void route(@NotNull List<Level> levels, @NotNull List<LayoutEdge> loops, @NotNull List<LayoutEdge> innerEdges) {
        Side bottoms = new Side();
        Side tops = new Side();
        List<Runnable> lines = new ArrayList<>();
        for (Level level : levels) {
            for (Level.Link link : level.links) {
                LayoutNode upper = link.turned ? link.edge.getTo() : link.edge.getFrom();
                LayoutNode lower = link.turned ? link.edge.getFrom() : link.edge.getTo();
                double upperX;
                double lowerX;
                if (link.waypoints.isEmpty()) {
                    double left = Math.max(upper.x, lower.x);
                    double right = Math.min(upper.x + upper.width, lower.x + lower.width);
                    // A vertical line, if possible.
                    upperX = left < right ? (left + right) / 2 : getCenter(lower);
                    lowerX = left < right ? upperX : getCenter(upper);
                } else {
                    upperX = link.waypoints.getFirst().x;
                    lowerX = link.waypoints.getLast().x;
                }
                Port start = bottoms.add(upper, link.edge, upperX);
                Port end = tops.add(lower, link.edge, lowerX);
                lines.add(() -> createLine(level, link, start, end));
            }
        }
        spreadPorts(bottoms);
        spreadPorts(tops);
        lines.forEach(Runnable::run);

        routeLoops(loops);
        routeInnerEdges(innerEdges);
    }

    private static double getCenter(@NotNull LayoutNode node) {
        return node.x + node.width / 2.0;
    }

    /**
     * Ensures that the ends are on the border of the node and have some distance.
     */
    private void spreadPorts(@NotNull Side side) {
        for (Map.Entry<LayoutNode, List<Port>> entry : side.ports.entrySet()) {
            LayoutNode node = entry.getKey();
            List<Port> ports = entry.getValue();
            double distance = Math.min(options.edgeGap(), node.width / (ports.size() + 1.0));
            double left = node.x + distance;
            double right = node.x + node.width - distance;
            ports.sort(Comparator.<Port>comparingDouble(port -> port.x).thenComparingInt(port -> port.edge.index));
            double[] positions = new double[ports.size()];
            double[] distances = new double[ports.size()];
            for (int i = 0; i < positions.length; i++) {
                positions[i] = Math.max(left, Math.min(right, ports.get(i).x));
                distances[i] = distance;
            }
            Spacing.spread(positions, distances);
            // Move ports that are now beside the node back. There is enough space for all.
            int last = positions.length - 1;
            for (int i = 0; i <= last; i++) {
                positions[i] = Math.max(positions[i], i == 0 ? left : positions[i - 1] + distance);
            }
            for (int i = last; i >= 0; i--) {
                positions[i] = Math.min(positions[i], i == last ? right : positions[i + 1] - distance);
                ports.get(i).x = positions[i];
            }
        }
    }

    private void createLine(@NotNull Level level, @NotNull Level.Link link, @NotNull Port start, @NotNull Port end) {
        List<LayoutPoint> points = new ArrayList<>();
        int startX = (int) Math.round(start.x);
        int endX = (int) Math.round(end.x);
        addPoint(points, startX, start.node.y + start.node.height);
        addPoint(points, startX, level.getBottom(link.upper));
        List<LayoutPoint> waypoints = new ArrayList<>();
        for (Level.Item waypoint : link.waypoints) {
            for (List<LayoutPoint> list : List.of(points, waypoints)) {
                addPoint(list, waypoint.x, level.getTop(waypoint));
                addPoint(list, waypoint.x, level.getBottom(waypoint));
            }
        }
        addPoint(points, endX, level.getTop(link.lower));
        addPoint(points, endX, end.node.y);
        if (link.turned) {
            Collections.reverse(points);
            Collections.reverse(waypoints);
        }
        link.edge.points = points;
        link.edge.waypoints = waypoints;
    }

    /**
     * Adds a point. Ignores duplicates and removes points in the middle of a vertical line.
     */
    private static void addPoint(@NotNull List<LayoutPoint> points, int x, int y) {
        LayoutPoint point = new LayoutPoint(x, y);
        int size = points.size();
        if (size > 0 && points.get(size - 1).equals(point)) {
            return;
        }
        if (size > 1 && points.get(size - 1).x() == x && points.get(size - 2).x() == x) {
            points.remove(size - 1);
        }
        points.add(point);
    }

    /**
     * Draws the loops as small rectangles at the right side of the nodes.
     */
    private void routeLoops(@NotNull List<LayoutEdge> loops) {
        Map<LayoutNode, List<LayoutEdge>> loopsOfNodes = new LinkedHashMap<>();
        for (LayoutEdge edge : loops) {
            loopsOfNodes.computeIfAbsent(edge.getFrom(), key -> new ArrayList<>()).add(edge);
        }
        int size = Math.min(options.nodeGap(), options.padding()) / 2;
        for (Map.Entry<LayoutNode, List<LayoutEdge>> entry : loopsOfNodes.entrySet()) {
            LayoutNode node = entry.getKey();
            List<LayoutEdge> edges = entry.getValue();
            int right = node.x + node.width;
            double step = node.height / (edges.size() * 2 + 1.0);
            for (int i = 0; i < edges.size(); i++) {
                int top = node.y + (int) Math.round(step * (2 * i + 1));
                int bottom = node.y + (int) Math.round(step * (2 * i + 2));
                edges.get(i).points = List.of(new LayoutPoint(right, top), new LayoutPoint(right + size, top),
                        new LayoutPoint(right + size, bottom), new LayoutPoint(right, bottom));
            }
        }
    }

    /**
     * Draws the edges between a node and a node inside of it as horizontal lines from the left border.
     */
    private void routeInnerEdges(@NotNull List<LayoutEdge> innerEdges) {
        Map<LayoutNode, List<LayoutEdge>> edgesOfNodes = new LinkedHashMap<>();
        for (LayoutEdge edge : innerEdges) {
            LayoutNode inner = edge.getFrom().contains(edge.getTo()) ? edge.getTo() : edge.getFrom();
            edgesOfNodes.computeIfAbsent(inner, key -> new ArrayList<>()).add(edge);
        }
        for (Map.Entry<LayoutNode, List<LayoutEdge>> entry : edgesOfNodes.entrySet()) {
            LayoutNode inner = entry.getKey();
            List<LayoutEdge> edges = entry.getValue();
            for (int i = 0; i < edges.size(); i++) {
                LayoutEdge edge = edges.get(i);
                int y = inner.y + (int) Math.round(inner.height * (i + 1) / (edges.size() + 1.0));
                LayoutNode outer = edge.getFrom() == inner ? edge.getTo() : edge.getFrom();
                LayoutPoint outerPoint = new LayoutPoint(outer.x, y);
                LayoutPoint innerPoint = new LayoutPoint(inner.x, y);
                edge.points = edge.getFrom() == inner ? List.of(innerPoint, outerPoint)
                        : List.of(outerPoint, innerPoint);
            }
        }
    }
}
