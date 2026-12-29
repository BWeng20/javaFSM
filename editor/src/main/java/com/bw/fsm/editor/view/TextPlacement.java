package com.bw.fsm.editor.view;

import org.jetbrains.annotations.NotNull;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Moves the texts of transitions that leave the same state, so they don't cover each other.
 */
final class TextPlacement {

    /**
     * The sides of a state where transitions can be connected.
     */
    enum Side {
        LEFT, RIGHT, TOP, BOTTOM;

        boolean isVertical() {
            return this == LEFT || this == RIGHT;
        }
    }

    /**
     * Minimal distance between two texts.
     */
    static final float GAP = 1;

    /**
     * Texts that touch each other, so they are moved together.
     */
    private static final class Block {

        private final List<Rectangle2D.Float> texts = new ArrayList<>();
        private float height;
        /**
         * Sum of the best positions for the block, one for each text.
         */
        private float wanted;

        Block(@NotNull Rectangle2D.Float text) {
            texts.add(text);
            height = text.height + GAP;
            wanted = text.y;
        }

        float getTop() {
            return wanted / texts.size();
        }

        void append(@NotNull Block next) {
            wanted += next.wanted - next.texts.size() * height;
            height += next.height;
            texts.addAll(next.texts);
        }
    }

    private TextPlacement() {
    }

    /**
     * Gets the vertical distances the texts have to be moved.
     *
     * @param texts The bounds of all texts by side, in the order of the transitions from top to bottom.
     * @return The distances by the given objects, 0 for texts that can stay.
     */
    static @NotNull Map<Rectangle2D.Float, Float> getOffsets(@NotNull Map<Side, List<Rectangle2D.Float>> texts) {
        Map<Rectangle2D.Float, Float> offsets = new IdentityHashMap<>();
        for (Side side : List.of(Side.LEFT, Side.RIGHT)) {
            stack(texts.getOrDefault(side, List.of()), offsets);
        }
        List<Rectangle2D.Float> placed = new ArrayList<>();
        offsets.forEach((text, offset) ->
                placed.add(new Rectangle2D.Float(text.x, text.y + offset, text.width, text.height)));
        arrangeSteps(texts.getOrDefault(Side.TOP, List.of()), -1, placed, offsets);
        arrangeSteps(texts.getOrDefault(Side.BOTTOM, List.of()), 1, placed, offsets);
        return offsets;
    }

    /**
     * Places the texts below each other, each one as near as possible to its original position.
     */
    private static void stack(@NotNull List<Rectangle2D.Float> texts, @NotNull Map<Rectangle2D.Float, Float> offsets) {
        List<Block> blocks = new ArrayList<>();
        for (Rectangle2D.Float text : texts) {
            blocks.add(new Block(text));
            while (blocks.size() > 1
                    && blocks.get(blocks.size() - 2).getTop() + blocks.get(blocks.size() - 2).height > blocks.getLast().getTop()) {
                Block last = blocks.removeLast();
                blocks.getLast().append(last);
            }
        }
        for (Block block : blocks) {
            float y = block.getTop();
            for (Rectangle2D.Float text : block.texts) {
                offsets.put(text, y - text.y);
                y += text.height + GAP;
            }
        }
    }

    /**
     * The transitions are side by side, so the texts of the left ones are moved away from the state.
     *
     * @param direction 1 to move them down, -1 to move them up.
     * @param placed    The texts that must not be covered. The new ones are added.
     */
    private static void arrangeSteps(@NotNull List<Rectangle2D.Float> texts, int direction,
                                     @NotNull List<Rectangle2D.Float> placed,
                                     @NotNull Map<Rectangle2D.Float, Float> offsets) {
        // The nearest ones first, so each text only has to be moved in one direction.
        for (Rectangle2D.Float text : texts.stream()
                .sorted(Comparator.comparingDouble(Rectangle2D.Float::getX).reversed()).toList()) {
            Rectangle2D.Float moved = new Rectangle2D.Float(text.x, text.y, text.width, text.height);
            for (int i = 0; i < placed.size(); ++i) {
                Rectangle2D.Float other = placed.get(i);
                if (moved.intersects(other)) {
                    moved.y = direction > 0 ? other.y + other.height + GAP : other.y - moved.height - GAP;
                    // It possibly covers one of the first ones now.
                    i = -1;
                }
            }
            placed.add(moved);
            offsets.put(text, moved.y - text.y);
        }
    }
}
