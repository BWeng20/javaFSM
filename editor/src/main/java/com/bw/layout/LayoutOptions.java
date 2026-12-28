package com.bw.layout;

/**
 * Distances used by the layout.
 *
 * @param nodeGap Horizontal distance between neighbours. Has to be big enough for self-loops.
 * @param edgeGap Horizontal distance between edges and between edges and nodes.
 * @param rowGap  Vertical distance between the rows of a level.
 * @param padding Distance between the border of a node and its children.
 */
public record LayoutOptions(int nodeGap, int edgeGap, int rowGap, int padding) {

    /**
     * Default distances, matches normal text sizes.
     */
    public static final LayoutOptions DEFAULT = new LayoutOptions(40, 16, 50, 20);

    /**
     * Checks the distances.
     */
    public LayoutOptions {
        if (nodeGap < 1 || edgeGap < 1 || rowGap < 1 || padding < 1) {
            throw new IllegalArgumentException("All distances must be greater than 0");
        }
    }
}
