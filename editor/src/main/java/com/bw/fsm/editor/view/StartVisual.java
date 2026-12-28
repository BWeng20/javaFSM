package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.PosAndBounds;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.Circle;
import com.bw.graph.visual.GenericPrimitiveVisual;
import com.bw.graph.visual.VisualFlags;

import org.jetbrains.annotations.NotNull;

/**
 * Visual to show a start-state.
 */
public class StartVisual extends GenericPrimitiveVisual {

    private static final float SELECTION_DISTANCE = 5;

    private final StateNode _parentState;

    /**
     * Create a new start node visual.
     *
     * @param parentState The state that contains the start node.
     * @param x           Center X, only used if no position is stored.
     * @param y           Center Y, only used if no position is stored.
     * @param radius      The radius of the circle.
     */
    public StartVisual(@NotNull StateNode parentState, float x, float y, float radius,
                       @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(null, configuration, style);
        _parentState = parentState;

        Circle circle = new Circle(0, 0, radius, configuration, style, VisualFlags.ALWAYS);
        circle.setFill(true);
        addDrawingPrimitive(circle);
        Circle circleActive = new Circle(0, 0, radius + SELECTION_DISTANCE, configuration, style, VisualFlags.ALWAYS);
        circleActive.setDrawConditionFlags(VisualFlags.SELECTED, false);
        addDrawingPrimitive(circleActive);

        PosAndBounds stored = parentState.getStartPosition();
        if (stored != null) {
            setAbsolutePosition(stored.position(), null);
        } else {
            setAbsolutePosition(x, y, null);
        }
    }

    /**
     * Gets the state that contains this start node.
     */
    public @NotNull StateNode getParentState() {
        return _parentState;
    }
}
