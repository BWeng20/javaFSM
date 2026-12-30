package com.bw.fsm.editor.view;

import com.bw.graph.GraphConfiguration;
import com.bw.graph.VisualModel;
import com.bw.graph.primitive.Line;
import com.bw.graph.primitive.ModelPrimitive;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.util.InsetsFloat;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.VisualFlags;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.FontMetrics;

/**
 * Shows the name as title and a small image of the inner states. Used by diagrams that show one level at a time.
 */
final class DetailedShape implements StateShape {

    private static final float TEXT_MARGIN = 10;

    private final @Nullable VisualModel childModel;
    private final float minimalWidth;

    /**
     * @param childModel The model with the inner states or null.
     */
    DetailedShape(@Nullable VisualModel childModel, float minimalWidth) {
        this.childModel = childModel;
        this.minimalWidth = minimalWidth;
    }

    @Override
    public @NotNull Dimension2DFloat getContentSize(@NotNull StateInfo state, @NotNull FontMetrics metrics,
                                                    @NotNull GraphConfiguration configuration) {
        float width = Math.max(metrics.stringWidth(state.getLabel()) + TEXT_MARGIN, minimalWidth);
        float height = 5 * metrics.getHeight();
        if (state.hasChildren()) {
            Dimension2DFloat dim = configuration._innerModelBoxMinDimension;
            InsetsFloat insets = configuration._innerModelBoxInsets;
            width = Math.max(width, dim._width + insets._right + insets._left);
            height = Math.max(height, dim._height + insets._top + insets._bottom);
        }
        return new Dimension2DFloat(width, height);
    }

    @Override
    public float getLabelDistance(@NotNull StateInfo state, @NotNull FontMetrics metrics) {
        return metrics.getHeight() * 0.25f;
    }

    @Override
    public void addContent(@NotNull GenericPrimitiveVisual visual, @NotNull StateInfo state,
                           @NotNull Dimension2DFloat size, float frameDistance,
                           @NotNull GraphConfiguration configuration, @NotNull FsmStyles styles) {
        final float y = frameDistance + styles.stateInner().getFontMetrics().getHeight() * 1.5f;
        visual.addDrawingPrimitive(new Line(frameDistance, y, size._width - frameDistance, y, configuration,
                styles.stateInner(), VisualFlags.ALWAYS));

        if (childModel != null) {
            ModelPrimitive image = new ModelPrimitive(0, 0, configuration, styles.stateInner(), VisualFlags.ALWAYS);
            InsetsFloat insets = configuration._innerModelBoxInsets;
            image.setInsets(insets);
            image.setBoxSize(new Dimension2DFloat(size._width - insets._left - insets._right,
                    size._height - insets._top - insets._bottom));
            image.setChildModel(childModel);
            visual.addDrawingPrimitive(image);
        }
    }
}
