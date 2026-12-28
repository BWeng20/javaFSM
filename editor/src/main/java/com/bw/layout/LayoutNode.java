package com.bw.layout;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A box of the graph, possibly with other boxes inside.
 */
public final class LayoutNode {

    private final @Nullable String id;
    private final @Nullable LayoutNode parent;
    private final List<LayoutNode> children = new ArrayList<>();

    /**
     * Size of the own content, e.g. the title.
     */
    final int contentWidth;
    final int contentHeight;

    /**
     * Position in the list of children of the parent.
     */
    final int index;

    int x;
    int y;
    int width;
    int height;

    LayoutNode(@Nullable String id, @Nullable LayoutNode parent, int contentWidth, int contentHeight) {
        this.id = id;
        this.parent = parent;
        this.contentWidth = contentWidth;
        this.contentHeight = contentHeight;
        this.index = parent == null ? 0 : parent.children.size();
    }

    void addChild(@NotNull LayoutNode child) {
        children.add(child);
    }

    /**
     * Gets the id. Null for the root.
     */
    public @Nullable String getId() {
        return id;
    }

    /**
     * Gets the parent. Null for the root.
     */
    public @Nullable LayoutNode getParent() {
        return parent;
    }

    /**
     * Gets the direct children in the order they were added.
     */
    public @NotNull List<LayoutNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    /**
     * Gets the absolute left position.
     */
    public int getX() {
        return x;
    }

    /**
     * Gets the absolute top position.
     */
    public int getY() {
        return y;
    }

    /**
     * Gets the width, including all children.
     */
    public int getWidth() {
        return width;
    }

    /**
     * Gets the height, including all children.
     */
    public int getHeight() {
        return height;
    }

    /**
     * Checks if the other node is somewhere inside this node. A node is not inside itself.
     */
    public boolean contains(@NotNull LayoutNode other) {
        return childOnPathTo(other) != null;
    }

    /**
     * Gets the direct child that is or contains the other node.
     *
     * @return The child or null if the other node is not inside this node.
     */
    @Nullable LayoutNode childOnPathTo(@NotNull LayoutNode other) {
        LayoutNode node = other;
        while (node != null && node.parent != this) {
            node = node.parent;
        }
        return node;
    }

    @Override
    public String toString() {
        return id + " [" + x + "," + y + " " + width + "x" + height + "]";
    }
}
