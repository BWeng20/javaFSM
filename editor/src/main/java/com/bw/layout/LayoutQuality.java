package com.bw.layout;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Measures the quality of a layout. All values should be as small as possible.
 *
 * @param overlappingNodes Number of neighbours that overlap and of nodes that are not completely inside their parent.
 *                         Has to be 0.
 * @param passedNodes      Number of nodes that are passed by an edge that has nothing to do with them. If an edge
 *                         passes a node and nodes inside of it, only the outer one is counted.
 * @param crossings        Number of crossings between edges.
 */
public record LayoutQuality(int overlappingNodes, int passedNodes, int crossings) {

    /**
     * Measures a graph after the layout.
     */
    public static @NotNull LayoutQuality measure(@NotNull LayoutGraph graph) {
        int overlapping = countOverlapping(graph.getRoot());
        for (LayoutNode node : graph.getNodes()) {
            overlapping += countOverlapping(node);
        }
        int passed = 0;
        int crossings = 0;
        List<LayoutEdge> edges = graph.getEdges();
        for (int i = 0; i < edges.size(); i++) {
            passed += countPassed(edges.get(i), graph.getRoot());
            for (int k = i + 1; k < edges.size(); k++) {
                crossings += countCrossings(edges.get(i).getPoints(), edges.get(k).getPoints());
            }
        }
        return new LayoutQuality(overlapping, passed, crossings);
    }

    private static int countOverlapping(@NotNull LayoutNode parent) {
        int count = 0;
        List<LayoutNode> children = parent.getChildren();
        for (int i = 0; i < children.size(); i++) {
            LayoutNode a = children.get(i);
            if (a.x < parent.x || a.y < parent.y || a.x + a.width > parent.x + parent.width
                    || a.y + a.height > parent.y + parent.height) {
                count++;
            }
            for (int k = i + 1; k < children.size(); k++) {
                LayoutNode b = children.get(k);
                if (a.x < b.x + b.width && b.x < a.x + a.width && a.y < b.y + b.height && b.y < a.y + a.height) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int countPassed(@NotNull LayoutEdge edge, @NotNull LayoutNode parent) {
        int count = 0;
        for (LayoutNode node : parent.getChildren()) {
            if (isPassed(edge.getPoints(), node)) {
                boolean isEnd = node == edge.getFrom() || node == edge.getTo();
                if (node.contains(edge.getFrom()) || node.contains(edge.getTo()) || isEnd) {
                    count += countPassed(edge, node);
                } else {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean isPassed(@NotNull List<LayoutPoint> points, @NotNull LayoutNode node) {
        for (int i = 1; i < points.size(); i++) {
            if (isPassed(points.get(i - 1), points.get(i), node)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if a part of the line is inside the node. The border doesn't count.
     */
    private static boolean isPassed(@NotNull LayoutPoint a, @NotNull LayoutPoint b, @NotNull LayoutNode node) {
        double[] range = {0, 1};
        return clip(a.x(), b.x(), node.x, node.x + node.width, range)
                && clip(a.y(), b.y(), node.y, node.y + node.height, range);
    }

    private static boolean clip(int a, int b, int min, int max, double @NotNull [] range) {
        if (a == b) {
            return a > min && a < max;
        }
        double first = (min - a) / (double) (b - a);
        double second = (max - a) / (double) (b - a);
        range[0] = Math.max(range[0], Math.min(first, second));
        range[1] = Math.min(range[1], Math.max(first, second));
        return range[1] - range[0] > 1e-9;
    }

    private static int countCrossings(@NotNull List<LayoutPoint> first, @NotNull List<LayoutPoint> second) {
        int count = 0;
        for (int i = 1; i < first.size(); i++) {
            for (int k = 1; k < second.size(); k++) {
                LayoutPoint a = first.get(i - 1);
                LayoutPoint b = first.get(i);
                LayoutPoint c = second.get(k - 1);
                LayoutPoint d = second.get(k);
                if (getSide(a, b, c) * getSide(a, b, d) < 0 && getSide(c, d, a) * getSide(c, d, b) < 0) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Gets on which side of the line from a to b the point is.
     */
    private static int getSide(@NotNull LayoutPoint a, @NotNull LayoutPoint b, @NotNull LayoutPoint point) {
        long side = (long) (b.x() - a.x()) * (point.y() - a.y()) - (long) (b.y() - a.y()) * (point.x() - a.x());
        return Long.signum(side);
    }
}
