package com.bw.fsm.editor.view;

import org.jetbrains.annotations.NotNull;

import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Leads the arrows of start nodes around other states, e.g. to parallel states in the second column.<br>
 * The start node is on the left side of the diagram. So the arrow passes the states in front of its target from left to
 * right, through the gaps above, between or below them.
 */
final class StartRoute {

    /**
     * Minimal distance between the arrow and the states.
     */
    static final float DISTANCE = 10;

    /**
     * States that are above each other.
     */
    private static final class Column {
        private final List<Rectangle2D.Float> boxes = new ArrayList<>();
        private float right;

        void add(@NotNull Rectangle2D.Float box) {
            right = boxes.isEmpty() ? box.x + box.width : Math.max(right, box.x + box.width);
            boxes.add(box);
        }

        float getLeft() {
            return boxes.getFirst().x;
        }

        /**
         * Gets the position next to y where the column can be passed.
         */
        float getPassage(float y) {
            List<Rectangle2D.Float> sorted = boxes.stream().sorted(Comparator.comparingDouble(box -> box.y)).toList();
            // Above all states
            float best = Math.min(y, sorted.getFirst().y - DISTANCE);
            float bottom = sorted.getFirst().y;
            for (int i = 0; i < sorted.size(); ++i) {
                bottom = Math.max(bottom, sorted.get(i).y + sorted.get(i).height);
                float top = bottom + DISTANCE;
                float end = i + 1 < sorted.size() ? sorted.get(i + 1).y - DISTANCE : Float.MAX_VALUE;
                if (top <= end) {
                    float passage = Math.max(top, Math.min(end, y));
                    if (Math.abs(passage - y) < Math.abs(best - y)) {
                        best = passage;
                    }
                }
            }
            return best;
        }
    }

    private StartRoute() {
    }

    /**
     * Gets the points the arrow needs to avoid the other states.
     *
     * @param start  The start node.
     * @param target The bounds of the target.
     * @param others The bounds of all other states.
     * @return The points from start to target. Empty if nothing is in the way or if the target is not on the right side.
     */
    static @NotNull List<Point2D.Float> getPoints(@NotNull Point2D.Float start, @NotNull Rectangle2D.Float target,
                                                  @NotNull List<Rectangle2D.Float> others) {
        List<Rectangle2D.Float> passed = others.stream()
                .filter(box -> box.x > start.x && box.x + DISTANCE < target.x)
                .sorted(Comparator.comparingDouble(box -> box.x)).toList();
        float targetY = (float) target.getCenterY();
        // The direct arrow, see Path
        QuadCurve2D.Float direct = new QuadCurve2D.Float(start.x, start.y, (start.x + target.x) / 2, targetY,
                target.x, targetY);
        if (passed.stream().noneMatch(box -> direct.intersects(box.x - DISTANCE / 2, box.y - DISTANCE / 2,
                box.width + DISTANCE, box.height + DISTANCE))) {
            return List.of();
        }

        List<Column> columns = new ArrayList<>();
        for (Rectangle2D.Float box : passed) {
            // The arrow needs some space to change its height between two columns.
            if (columns.isEmpty() || box.x > columns.getLast().right + 2 * DISTANCE) {
                columns.add(new Column());
            }
            columns.getLast().add(box);
        }
        List<Point2D.Float> points = new ArrayList<>();
        for (Column column : columns) {
            float left = column.getLeft();
            float right = Math.min(column.right, target.x - DISTANCE);
            float part = ((left + right) / 2 - start.x) / (target.x - start.x);
            float y = column.getPassage(start.y + (targetY - start.y) * part);
            points.add(new Point2D.Float(left, y));
            points.add(new Point2D.Float(right, y));
        }
        return points;
    }
}
