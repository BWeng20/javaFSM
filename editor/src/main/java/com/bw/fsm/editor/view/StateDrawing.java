package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.Alignment;
import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.Rectangle;
import com.bw.graph.primitive.Text;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.VisualFlags;

import org.jetbrains.annotations.NotNull;

import java.awt.FontMetrics;

/**
 * Draws the states of all diagrams. The differences are defined by the {@link StateShape}.
 *
 * @param frame The outer frame.
 * @param label The name.
 */
public record StateDrawing(@NotNull Rectangle frame, @NotNull Text label) {

    private static final float FINAL_FRAME_DISTANCE = 5;

    /**
     * Gets the size a state needs at least.
     */
    public static @NotNull Dimension2DFloat getMinimumSize(@NotNull StateInfo state, @NotNull StateShape shape,
                                                           @NotNull FontMetrics metrics,
                                                           @NotNull GraphConfiguration configuration) {
        Dimension2DFloat size = shape.getContentSize(state, metrics, configuration);
        size._width += 2 * getFrameDistance(state);
        size._height += 2 * getFrameDistance(state);
        return size;
    }

    private static float getFrameDistance(@NotNull StateInfo state) {
        return state.kind() == StateNode.Kind.FINAL ? FINAL_FRAME_DISTANCE : 0;
    }

    /**
     * Adds the primitives of a state to its visual.
     *
     * @return The primitives that can be used for editing.
     */
    public static @NotNull StateDrawing addTo(@NotNull GenericPrimitiveVisual visual, @NotNull StateInfo state,
                                              @NotNull StateShape shape, @NotNull Dimension2DFloat size,
                                              @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        final DrawStyle outline = styles.getOutline(state);
        final float arcSize = configuration._stateCornerArcSize;
        Rectangle frame = new Rectangle(0, 0, size._width, size._height, arcSize, configuration, outline,
                VisualFlags.ALWAYS);
        frame.setFill(true);
        visual.addDrawingPrimitive(frame);

        final float d = getFrameDistance(state);
        if (d > 0) {
            visual.addDrawingPrimitive(new Rectangle(d, d, size._width - 2 * d, size._height - 2 * d, arcSize - d,
                    configuration, outline, VisualFlags.ALWAYS));
        }

        Text label = new Text(0, d, state.getLabel(), configuration, styles.stateInner(), VisualFlags.ALWAYS);
        label.setAlignment(Alignment.Center);
        label.setInsets(shape.getLabelDistance(state, styles.stateInner().getFontMetrics()), 0, 0, 0);
        visual.addDrawingPrimitive(label);

        shape.addContent(visual, state, size, d, configuration, styles);
        return new StateDrawing(frame, label);
    }
}
