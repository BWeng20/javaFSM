package com.bw.fsm.editor.document;

import java.awt.geom.Point2D;
import java.util.List;
import java.util.Map;

/**
 * Parts of a layout to store.
 *
 * @param positions      The positions of the states.
 * @param startPositions The positions of the start nodes, the key is the state that contains the start node.
 * @param paths          The control points of transitions.
 */
public record DiagramLayout(Map<StateNode, PosAndBounds> positions, Map<StateNode, PosAndBounds> startPositions,
                            Map<TransitionNode, List<Point2D.Float>> paths) {

    public static final DiagramLayout EMPTY = new DiagramLayout(Map.of(), Map.of(), Map.of());
}
