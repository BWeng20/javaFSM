package com.bw.fsm.editor.view;

import com.bw.fsm.editor.view.TextPlacement.Side;
import org.testng.annotations.Test;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class TextPlacementTest {

    private static List<Rectangle2D.Float> move(Map<Side, List<Rectangle2D.Float>> texts) {
        Map<Rectangle2D.Float, Float> offsets = TextPlacement.getOffsets(texts);
        return texts.values().stream().flatMap(List::stream)
                .map(text -> new Rectangle2D.Float(text.x, text.y + offsets.get(text), text.width, text.height)).toList();
    }

    @Test
    public void freeTextsStay() {
        List<Rectangle2D.Float> texts = List.of(new Rectangle2D.Float(0, 0, 50, 16), new Rectangle2D.Float(0, 20, 50, 16),
                new Rectangle2D.Float(0, 100, 50, 32));
        assertEquals(move(Map.of(Side.RIGHT, texts)), texts);
        assertEquals(move(Map.of(Side.BOTTOM, texts)), texts);
        assertTrue(TextPlacement.getOffsets(Map.of()).isEmpty());
    }

    @Test
    public void textsAreMovedInBothDirections() {
        List<Rectangle2D.Float> moved = move(Map.of(Side.LEFT,
                List.of(new Rectangle2D.Float(0, 100, 50, 19), new Rectangle2D.Float(0, 100, 50, 19))));
        assertEquals(moved.stream().map(text -> text.y).toList(), List.of(90f, 110f));
    }

    @Test
    public void textsDontCoverEachOther() {
        Random random = new Random(1);
        for (int run = 0; run < 500; ++run) {
            Map<Side, List<Rectangle2D.Float>> texts = new EnumMap<>(Side.class);
            for (Side side : Side.values()) {
                // The state is between 100 and 200
                float x = side == Side.RIGHT ? 205 : 20;
                float y = side == Side.TOP ? 80 : 205;
                List<Rectangle2D.Float> list = new ArrayList<>();
                for (int i = random.nextInt(8); i > 0; --i) {
                    float height = 16 * (1 + random.nextInt(3));
                    list.add(side.isVertical()
                            ? new Rectangle2D.Float(x, 80 + random.nextInt(120), 75, height)
                            : new Rectangle2D.Float(100 + random.nextInt(100), y, 20 + random.nextInt(150), height));
                }
                texts.put(side, list);
            }
            List<Rectangle2D.Float> moved = move(texts);
            for (int i = 0; i < moved.size(); ++i) {
                for (int j = 0; j < i; ++j) {
                    assertFalse(moved.get(i).intersects(moved.get(j)), "run " + run + ": " + moved);
                }
            }
        }
    }
}
