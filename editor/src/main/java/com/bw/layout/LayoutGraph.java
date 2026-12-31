package com.bw.layout;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A graph with nested nodes.<br>
 * The order of the nodes matters: the first node of a level is always in the top row. If a level has loops, the nodes
 * that were added first are placed on top.
 */
public final class LayoutGraph {

    private final LayoutNode root = new LayoutNode(null, null, 0, 0);
    private final Map<String, LayoutNode> nodesById = new HashMap<>();
    private final List<LayoutNode> nodes = new ArrayList<>();
    private final List<LayoutEdge> edges = new ArrayList<>();

    /**
     * Adds a node.
     *
     * @param id     Unique id.
     * @param parent The parent or null for a top-level node.
     * @param width  Width of the own content, e.g. of the title.
     * @param height Height of the own content. If the node has children, they are placed below this content.
     */
    public @NotNull LayoutNode addNode(@NotNull String id, @Nullable LayoutNode parent, int width, int height) {
        if (id == null) {
            throw new IllegalArgumentException("A node needs an id");
        }
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("Node '" + id + "' has a negative size");
        }
        LayoutNode parentNode = parent == null ? root : parent;
        checkNode(parentNode);
        if (nodesById.containsKey(id)) {
            throw new IllegalArgumentException("Node '" + id + "' already exists");
        }
        LayoutNode node = new LayoutNode(id, parentNode, width, height);
        nodesById.put(id, node);
        nodes.add(node);
        parentNode.addChild(node);
        return node;
    }

    /**
     * Adds an edge. Several edges between the same nodes and edges from a node to itself are possible.
     */
    public @NotNull LayoutEdge addEdge(@Nullable LayoutNode from, @Nullable LayoutNode to) {
        checkNode(from);
        checkNode(to);
        if (from == root || to == root) {
            throw new IllegalArgumentException("The root can't have edges");
        }
        LayoutEdge edge = new LayoutEdge(from, to, edges.size());
        edges.add(edge);
        return edge;
    }

    private void checkNode(@Nullable LayoutNode node) {
        if (node == null || (node != root && nodesById.get(node.getId()) != node)) {
            throw new IllegalArgumentException("Node " + node + " is not part of this graph");
        }
    }

    /**
     * Gets the invisible node that contains all others. After the layout its size is the size of the graph.
     */
    public @NotNull LayoutNode getRoot() {
        return root;
    }

    /**
     * Gets a node by id.
     *
     * @return The node or null.
     */
    public @Nullable LayoutNode getNode(@NotNull String id) {
        return nodesById.get(id);
    }

    /**
     * Gets all nodes, except the root, in the order they were added. Parents are always before their children.
     */
    public @NotNull List<LayoutNode> getNodes() {
        return Collections.unmodifiableList(nodes);
    }

    /**
     * Gets all edges in the order they were added.
     */
    public @NotNull List<LayoutEdge> getEdges() {
        return Collections.unmodifiableList(edges);
    }
}
