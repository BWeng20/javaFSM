package com.bw.layout;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Calculates the positions of all nodes and edges of a graph.<br>
 * Each node with children is a separate {@link Level}. As the size of a node depends on its children, the innermost
 * levels are handled first.
 */
public final class StateLayouter {

    private final LayoutOptions options;

    /**
     * Creates a layouter with default distances.
     */
    public StateLayouter() {
        this(LayoutOptions.DEFAULT);
    }

    /**
     * Creates a layouter.
     */
    public StateLayouter(@NotNull LayoutOptions options) {
        this.options = options;
    }

    /**
     * Calculates the layout. The same graph has always the same result.
     */
    public void layout(@NotNull LayoutGraph graph) {
        // The edges of each level. Key: the innermost node that contains both ends.
        Map<LayoutNode, List<LayoutEdge>> levelEdges = new HashMap<>();
        // Edges between a node and itself or between a node and a node inside of it. They don't affect the levels.
        List<LayoutEdge> loops = new ArrayList<>();
        List<LayoutEdge> innerEdges = new ArrayList<>();
        for (LayoutEdge edge : graph.getEdges()) {
            LayoutNode from = edge.getFrom();
            LayoutNode to = edge.getTo();
            if (from == to) {
                loops.add(edge);
            } else if (from.contains(to) || to.contains(from)) {
                innerEdges.add(edge);
            } else {
                LayoutNode common = from.getParent();
                while (!common.contains(to)) {
                    common = common.getParent();
                }
                levelEdges.computeIfAbsent(common, key -> new ArrayList<>()).add(edge);
            }
        }

        List<Level> levels = new ArrayList<>();
        // Parents are always before their children.
        List<LayoutNode> nodes = graph.getNodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            layoutLevel(nodes.get(i), levelEdges, levels);
        }
        layoutLevel(graph.getRoot(), levelEdges, levels);

        for (int i = levels.size() - 1; i >= 0; i--) {
            levels.get(i).moveToParent();
        }
        new EdgeRouter(options).route(levels, loops, innerEdges);
    }

    private void layoutLevel(@NotNull LayoutNode node, @NotNull Map<LayoutNode, List<LayoutEdge>> levelEdges,
                             @NotNull List<Level> levels) {
        node.x = 0;
        node.y = 0;
        node.width = node.contentWidth;
        node.height = node.contentHeight;
        if (!node.getChildren().isEmpty()) {
            Level level = new Level(node, options);
            level.layout(levelEdges.getOrDefault(node, List.of()));
            levels.add(level);
        }
    }
}
