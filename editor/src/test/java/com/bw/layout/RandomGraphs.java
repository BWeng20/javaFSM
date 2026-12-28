package com.bw.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Creates graphs for tests. The same seed has always the same result.
 */
final class RandomGraphs {

    private RandomGraphs() {
    }

    /**
     * Creates a graph.
     *
     * @param sameLevel If true, all edges connect children of the same parent.
     */
    static LayoutGraph create(long seed, int nodeCount, int edgeCount, boolean sameLevel) {
        Random random = new Random(seed);
        LayoutGraph graph = new LayoutGraph();
        List<LayoutNode> nodes = new ArrayList<>();
        for (int i = 0; i < nodeCount; i++) {
            LayoutNode parent = i < 3 || random.nextInt(4) == 0 ? null : nodes.get(random.nextInt((i + 2) / 2));
            nodes.add(graph.addNode("n" + i, parent, 20 + random.nextInt(120), 20 + random.nextInt(60)));
        }
        for (int i = 0; i < edgeCount; i++) {
            LayoutNode from = nodes.get(random.nextInt(nodeCount));
            List<LayoutNode> targets = sameLevel ? from.getParent().getChildren() : nodes;
            graph.addEdge(from, targets.get(random.nextInt(targets.size())));
        }
        return graph;
    }
}
