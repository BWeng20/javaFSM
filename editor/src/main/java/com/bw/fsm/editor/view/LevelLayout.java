package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionNode;
import com.bw.layout.LayoutEdge;
import com.bw.layout.LayoutGraph;
import com.bw.layout.LayoutNode;
import com.bw.layout.LayoutOptions;
import com.bw.layout.StateLayouter;

import org.jetbrains.annotations.NotNull;

import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Arranges states of one diagram that have no stored position.<br>
 * The texts are beside the transitions, so the states are arranged from left to right. The layout engine works from top
 * to bottom, therefore X and Y are swapped for it.
 */
class LevelLayout {

    private static final int GAP_Y = 40;
    private static final int GAP_X = 60;
    private static final int EDGE_GAP = 20;
    /**
     * After this height, states without transitions are placed in the next column.
     */
    private static final float COLUMN_HEIGHT = 600;
    /**
     * Minimal distance between transitions and states they don't belong to.
     */
    private static final float PASS_DISTANCE = 5;

    /**
     * A transition to one of its targets.
     */
    private record Connection(@NotNull TransitionNode transition, int targetIndex, @NotNull StateVisual source,
                              @NotNull StateVisual target) {
    }

    private final Map<StateVisual, Rectangle2D.Float> boxes = new LinkedHashMap<>();
    private final List<Connection> connections = new ArrayList<>();
    private final Map<TransitionNode, Map<Integer, List<Point2D.Float>>> routes = new HashMap<>();

    /**
     * Adds a state. The first ones are placed on the left side.
     *
     * @param width  The needed width, including everything that belongs to the state.
     * @param height The needed height.
     */
    void addState(@NotNull StateVisual state, float width, float height) {
        boxes.put(state, new Rectangle2D.Float(0, 0, width, height));
    }

    /**
     * Adds a transition. Ignored if it doesn't connect two different states of this layout.
     */
    void addTransition(@NotNull TransitionNode transition, int targetIndex, @NotNull StateVisual source,
                       @NotNull StateVisual target) {
        if (source != target && boxes.containsKey(source) && boxes.containsKey(target)) {
            connections.add(new Connection(transition, targetIndex, source, target));
        }
    }

    /**
     * Moves all states.
     *
     * @param x         Left border of the diagram.
     * @param y         Top border of the diagram.
     * @param textWidth Maximal width of the text at the transitions.
     */
    void arrange(float x, float y, float textWidth) {
        float bottom = arrangeConnected(x, y, Math.max(GAP_X, (int) Math.ceil(textWidth)));
        arrangeOthers(x, bottom);
        boxes.forEach((state, box) -> state.setAbsolutePosition(box.x, box.y, null));
    }

    /**
     * @return The top border for the other states.
     */
    private float arrangeConnected(float x, float y, int columnGap) {
        LayoutGraph graph = new LayoutGraph();
        Map<StateVisual, LayoutNode> nodes = new HashMap<>();
        boxes.forEach((state, box) -> {
            if (isConnected(state)) {
                nodes.put(state, graph.addNode(String.valueOf(nodes.size()), null, (int) Math.ceil(box.height),
                        (int) Math.ceil(box.width)));
            }
        });
        if (nodes.isEmpty()) {
            return y;
        }
        Map<Connection, LayoutEdge> edges = new LinkedHashMap<>();
        connections.forEach(connection -> edges.put(connection,
                graph.addEdge(nodes.get(connection.source()), nodes.get(connection.target()))));
        LayoutOptions options = new LayoutOptions(GAP_Y, EDGE_GAP, columnGap, 1);
        new StateLayouter(options).layout(graph);

        final float left = x - options.padding();
        final float top = y - options.padding();
        nodes.forEach((state, node) -> {
            Rectangle2D.Float box = boxes.get(state);
            box.x = left + node.getY();
            box.y = top + node.getX();
        });
        edges.forEach((connection, edge) -> {
            if (isBlocked(connection)) {
                routes.computeIfAbsent(connection.transition(), key -> new HashMap<>()).put(connection.targetIndex(),
                        edge.getWaypoints().stream()
                                .map(point -> new Point2D.Float(left + point.y(), top + point.x())).toList());
            }
        });
        return top + graph.getRoot().getWidth() + GAP_Y;
    }

    private boolean isConnected(@NotNull StateVisual state) {
        return connections.stream().anyMatch(connection -> connection.source() == state || connection.target() == state);
    }

    /**
     * Checks if the direct line between two states passes another one.
     */
    private boolean isBlocked(@NotNull Connection connection) {
        Rectangle2D.Float source = boxes.get(connection.source());
        Rectangle2D.Float target = boxes.get(connection.target());
        boolean isForward = source.x < target.x;
        Line2D.Double line = new Line2D.Double(isForward ? source.getMaxX() : source.x, source.getCenterY(),
                isForward ? target.x : target.getMaxX(), target.getCenterY());
        return boxes.entrySet().stream()
                .filter(entry -> entry.getKey() != connection.source() && entry.getKey() != connection.target()
                        && isConnected(entry.getKey()))
                .map(Map.Entry::getValue)
                .anyMatch(box -> line.intersects(box.x - PASS_DISTANCE, box.y - PASS_DISTANCE,
                        box.width + 2 * PASS_DISTANCE, box.height + 2 * PASS_DISTANCE));
    }

    /**
     * Places the states without transitions in columns, e.g. parallel states.
     */
    private void arrangeOthers(float left, float top) {
        float x = left;
        float y = top;
        float columnWidth = 0;
        for (Map.Entry<StateVisual, Rectangle2D.Float> entry : boxes.entrySet()) {
            if (isConnected(entry.getKey())) {
                continue;
            }
            if (y - top > COLUMN_HEIGHT) {
                x += columnWidth + GAP_X;
                y = top;
                columnWidth = 0;
            }
            Rectangle2D.Float box = entry.getValue();
            box.x = x;
            box.y = y;
            y += box.height + GAP_Y;
            columnWidth = Math.max(columnWidth, box.width);
        }
    }

    /**
     * Gets the points a transition needs to avoid other states.
     *
     * @return The points in the direction of the transition, possibly empty.
     */
    @NotNull List<Point2D.Float> getRoute(@NotNull TransitionNode transition, int targetIndex) {
        return routes.getOrDefault(transition, Map.of()).getOrDefault(targetIndex, List.of());
    }
}
