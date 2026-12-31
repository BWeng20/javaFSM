package com.bw.layout;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Layout of the direct children of one node. The children already have their final size.<br>
 * This is the usual layout in layers (Sugiyama, Tagawa and Toda 1981):
 * <ol>
 * <li>Turn some edges to get rid of loops and to keep the first child on top.</li>
 * <li>Assign the nodes to rows, all edges lead downwards.</li>
 * <li>Add waypoints to all rows that are passed by an edge.</li>
 * <li>Sort the rows to get few crossings.</li>
 * <li>Assign the coordinates.</li>
 * </ol>
 * Between the top and the bottom of a row edges are vertical, so they never touch the nodes of this level.
 */
final class Level {

    private static final int ORDER_SWEEPS = 16;
    private static final int POSITION_SWEEPS = 24;

    /**
     * A child or a waypoint of an edge.
     */
    static final class Item {
        /**
         * The child or null for a waypoint.
         */
        final @Nullable LayoutNode node;
        final int width;
        final int height;

        /**
         * Used to sort the items of a row and for the horizontal center.
         */
        double value;
        int row;
        int position;
        int x;

        final List<Item> above = new ArrayList<>();
        final List<Item> below = new ArrayList<>();
        final List<Link> links = new ArrayList<>();

        Item(@Nullable LayoutNode node, int width, int height) {
            this.node = node;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * An edge between two children or between nodes inside of them.
     */
    static final class Link {
        final LayoutEdge edge;
        /**
         * True if the edge leads upwards.
         */
        boolean turned;
        Item upper;
        Item lower;
        final List<Item> waypoints = new ArrayList<>();

        Link(@NotNull LayoutEdge edge, @NotNull Item from, @NotNull Item to) {
            this.edge = edge;
            this.upper = from;
            this.lower = to;
        }

        void turn() {
            turned = true;
            Item item = upper;
            upper = lower;
            lower = item;
        }
    }

    private final LayoutNode parent;
    private final LayoutOptions options;
    private final List<Item> items = new ArrayList<>();
    final List<Link> links = new ArrayList<>();
    private final List<List<Item>> rows = new ArrayList<>();
    private int[] rowTop;
    private int[] rowBottom;

    Level(@NotNull LayoutNode parent, @NotNull LayoutOptions options) {
        this.parent = parent;
        this.options = options;
    }

    /**
     * Calculates the position of all children relative to the parent and the size of the parent.
     *
     * @param edges The edges between different children or between nodes inside of them.
     */
    void layout(@NotNull List<LayoutEdge> edges) {
        for (LayoutNode child : parent.getChildren()) {
            items.add(new Item(child, child.width, child.height));
        }
        for (LayoutEdge edge : edges) {
            Link link = new Link(edge, getItem(edge.getFrom()), getItem(edge.getTo()));
            links.add(link);
            link.upper.links.add(link);
        }
        keepFirstOnTop();
        createRows(turnLoops());
        createWaypoints();
        sortRows();
        assignX();
        assignY();
    }

    private @NotNull Item getItem(@NotNull LayoutNode inner) {
        return items.get(parent.childOnPathTo(inner).index);
    }

    /**
     * Turns all edges that lead to the first child, also the ones of children that can't be reached from it. Otherwise,
     * they would be placed above it, between the first child and the start of the level.
     */
    private void keepFirstOnTop() {
        if (items.isEmpty()) {
            return;
        }
        Item first = items.getFirst();
        for (Link link : links) {
            if (link.lower == first) {
                link.upper.links.remove(link);
                link.turn();
                first.links.add(link);
            }
        }
    }

    /**
     * Turns the edges that close a loop.
     *
     * @return All items, sorted so that all edges lead to a later item.
     */
    private @NotNull List<Item> turnLoops() {
        List<Item> sorted = new ArrayList<>(items.size());
        // Without recursion, as the number of items is not limited.
        List<Item> path = new ArrayList<>();
        List<Link> loops = new ArrayList<>();
        final int isNew = 0;
        final int isOnPath = 1;
        final int isDone = 2;
        int[] states = new int[items.size()];
        int[] nextLinks = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            items.get(i).position = i;
        }
        for (Item start : items) {
            if (states[start.position] != isNew) {
                continue;
            }
            path.add(start);
            states[start.position] = isOnPath;
            while (!path.isEmpty()) {
                Item item = path.getLast();
                if (nextLinks[item.position] < item.links.size()) {
                    Link link = item.links.get(nextLinks[item.position]++);
                    int state = states[link.lower.position];
                    if (state == isNew) {
                        states[link.lower.position] = isOnPath;
                        path.add(link.lower);
                    } else if (state == isOnPath) {
                        loops.add(link);
                    }
                } else {
                    path.removeLast();
                    states[item.position] = isDone;
                    sorted.add(item);
                }
            }
        }
        for (Link link : loops) {
            link.upper.links.remove(link);
            link.turn();
            link.upper.links.add(link);
        }
        Collections.reverse(sorted);
        return sorted;
    }

    private void createRows(@NotNull List<Item> sorted) {
        boolean[] hasUpper = new boolean[items.size()];
        int last = 0;
        for (Item item : sorted) {
            for (Link link : item.links) {
                link.lower.row = Math.max(link.lower.row, item.row + 1);
                hasUpper[link.lower.position] = true;
            }
            last = Math.max(last, item.row);
        }
        // Avoid long edges, but keep the first child on top.
        for (Item item : items) {
            if (!hasUpper[item.position] && !item.links.isEmpty() && item != items.getFirst()) {
                int row = Integer.MAX_VALUE;
                for (Link link : item.links) {
                    row = Math.min(row, link.lower.row - 1);
                }
                item.row = row;
            }
        }
        for (int i = 0; i <= last; i++) {
            rows.add(new ArrayList<>());
        }
        for (Item item : items) {
            rows.get(item.row).add(item);
        }
    }

    private void createWaypoints() {
        for (Link link : links) {
            Item previous = link.upper;
            for (int row = link.upper.row + 1; row < link.lower.row; row++) {
                Item waypoint = new Item(null, 0, 0);
                waypoint.row = row;
                rows.get(row).add(waypoint);
                link.waypoints.add(waypoint);
                connect(previous, waypoint);
                previous = waypoint;
            }
            connect(previous, link.lower);
        }
    }

    private static void connect(@NotNull Item upper, @NotNull Item lower) {
        upper.below.add(lower);
        lower.above.add(upper);
    }

    /**
     * Sorts each row by the mean position of the connected items in the row before, alternating downwards and
     * upwards. Uses the best result.
     */
    private void sortRows() {
        for (List<Item> row : rows) {
            updatePositions(row);
        }
        long best = countCrossings();
        List<List<Item>> bestRows = copyRows();
        for (int sweep = 0; sweep < ORDER_SWEEPS && best > 0; sweep++) {
            boolean down = sweep % 2 == 0;
            for (int i = 1; i < rows.size(); i++) {
                List<Item> row = rows.get(down ? i : rows.size() - 1 - i);
                for (Item item : row) {
                    List<Item> connected = down ? item.above : item.below;
                    double sum = 0;
                    for (Item other : connected) {
                        sum += other.position;
                    }
                    item.value = connected.isEmpty() ? item.position : sum / connected.size();
                }
                row.sort(Comparator.comparingDouble(item -> item.value));
                updatePositions(row);
            }
            long crossings = countCrossings();
            if (crossings < best) {
                best = crossings;
                bestRows = copyRows();
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            rows.set(i, bestRows.get(i));
            updatePositions(rows.get(i));
        }
    }

    private @NotNull List<List<Item>> copyRows() {
        List<List<Item>> copy = new ArrayList<>(rows.size());
        for (List<Item> row : rows) {
            copy.add(new ArrayList<>(row));
        }
        return copy;
    }

    private static void updatePositions(@NotNull List<Item> row) {
        for (int i = 0; i < row.size(); i++) {
            row.get(i).position = i;
        }
    }

    private long countCrossings() {
        long crossings = 0;
        for (int i = 1; i < rows.size(); i++) {
            // Two edges cross if their ends have a different order. "tree" is a Fenwick tree with the number of edges
            // that end at each position.
            int[] tree = new int[rows.get(i).size() + 1];
            int count = 0;
            for (Item upper : rows.get(i - 1)) {
                for (Item lower : upper.below) {
                    int notCrossing = 0;
                    for (int k = lower.position + 1; k > 0; k -= k & -k) {
                        notCrossing += tree[k];
                    }
                    crossings += count - notCrossing;
                }
                for (Item lower : upper.below) {
                    for (int k = lower.position + 1; k < tree.length; k += k & -k) {
                        tree[k]++;
                    }
                    count++;
                }
            }
        }
        return crossings;
    }

    /**
     * Moves each item close to the mean position of the connected items.
     */
    private void assignX() {
        for (List<Item> row : rows) {
            double x = 0;
            for (int i = 0; i < row.size(); i++) {
                x += i == 0 ? 0 : getDistance(row, i);
                row.get(i).value = x;
            }
        }
        for (int sweep = 0; sweep < POSITION_SWEEPS; sweep++) {
            boolean down = sweep % 2 == 0;
            for (int i = 0; i < rows.size(); i++) {
                List<Item> row = rows.get(down ? i : rows.size() - 1 - i);
                double[] positions = new double[row.size()];
                double[] distances = new double[row.size()];
                for (int k = 0; k < positions.length; k++) {
                    Item item = row.get(k);
                    List<Item> connected = down ? item.above : item.below;
                    double sum = 0;
                    for (Item other : connected) {
                        sum += other.value;
                    }
                    positions[k] = connected.isEmpty() ? item.value : sum / connected.size();
                    distances[k] = k == 0 ? 0 : getDistance(row, k);
                }
                Spacing.spread(positions, distances);
                for (int k = 0; k < positions.length; k++) {
                    row.get(k).value = positions[k];
                }
            }
        }

        double left = Double.MAX_VALUE;
        for (List<Item> row : rows) {
            Item first = row.getFirst();
            left = Math.min(left, first.value - first.width / 2.0);
        }
        int width = 0;
        for (List<Item> row : rows) {
            for (Item item : row) {
                item.x = (int) Math.floor(item.value - item.width / 2.0 - left) + options.padding();
                width = Math.max(width, item.x + item.width);
            }
        }
        // The last item has possibly a loop.
        parent.width = width + options.padding();
        if (parent.width < parent.contentWidth) {
            int offset = (parent.contentWidth - parent.width) / 2;
            for (List<Item> row : rows) {
                for (Item item : row) {
                    item.x += offset;
                }
            }
            parent.width = parent.contentWidth;
        }
        for (Item item : items) {
            item.node.x = item.x;
        }
    }

    /**
     * Gets the distance between the center of an item and the previous one.
     */
    private double getDistance(@NotNull List<Item> row, int index) {
        Item previous = row.get(index - 1);
        Item item = row.get(index);
        int gap;
        if (previous.node != null && item.node != null) {
            gap = options.nodeGap();
        } else if (previous.node != null) {
            // The previous one has possibly a loop on the right side.
            gap = options.nodeGap() / 2 + options.edgeGap() / 2;
        } else {
            gap = options.edgeGap();
        }
        return (previous.width + item.width) / 2.0 + gap;
    }

    private void assignY() {
        rowTop = new int[rows.size()];
        rowBottom = new int[rows.size()];
        int y = parent.contentHeight + options.padding();
        for (int i = 0; i < rows.size(); i++) {
            int height = 0;
            for (Item item : rows.get(i)) {
                height = Math.max(height, item.height);
            }
            for (Item item : rows.get(i)) {
                if (item.node != null) {
                    item.node.y = y + (height - item.height) / 2;
                }
            }
            rowTop[i] = y;
            rowBottom[i] = y + height;
            y += height + options.rowGap();
        }
        parent.height = y - options.rowGap() + options.padding();
    }

    /**
     * Changes the relative positions of the children to absolute ones. Has to be called after the parent was moved.
     */
    void moveToParent() {
        for (List<Item> row : rows) {
            for (Item item : row) {
                item.x += parent.x;
                if (item.node != null) {
                    item.node.x += parent.x;
                    item.node.y += parent.y;
                }
            }
        }
        for (int i = 0; i < rowTop.length; i++) {
            rowTop[i] += parent.y;
            rowBottom[i] += parent.y;
        }
    }

    int getTop(@NotNull Item item) {
        return rowTop[item.row];
    }

    int getBottom(@NotNull Item item) {
        return rowBottom[item.row];
    }

    @Override
    public String toString() {
        return "Level of " + parent + " " + Arrays.toString(rowTop);
    }
}
