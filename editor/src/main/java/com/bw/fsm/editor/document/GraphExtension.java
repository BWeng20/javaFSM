package com.bw.fsm.editor.document;

/**
 * The attributes that extend SCXML by the layout of the diagram. Described in "schema/graph.xsd".
 */
final class GraphExtension {

    static final String NAMESPACE = "http://berndwengenroth.de/GraphExtension/1.0";
    /**
     * Used if the file declares no own prefix.
     */
    static final String DEFAULT_PREFIX = "md";

    /**
     * Position and bounds of a state.
     */
    static final String ATTR_POS = "pos";
    /**
     * Position and bounds of the start node inside a state.
     */
    static final String ATTR_START_POS = "start-pos";
    /**
     * Position of the connector at the source of a transition, relative to the source.
     */
    static final String ATTR_SOURCE_POS = "source-pos";
    /**
     * Positions of the connectors at the targets of a transition, relative to the targets.
     */
    static final String ATTR_TARGET_POS = "target-pos";
    /**
     * Positions of the control points of a transition.
     */
    static final String ATTR_PATH_CONTROL_POS = "path-control-pos";

    private GraphExtension() {
    }
}
