package com.bw.fsm.editor.view;

import com.bw.graph.GraphConfiguration;

/**
 * Finite Statemachine specific graph-configuration.
 */
public class FsmGraphConfiguration extends GraphConfiguration {

    /**
     * Minimal width of states in pixel.
     */
    public float _stateMinimalWidth = 50;

    /**
     * Creates a new instance with default values.
     */
    public FsmGraphConfiguration() {
        _antialiasing = true;
    }
}
