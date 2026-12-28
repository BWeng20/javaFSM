package com.bw.graph;

import com.bw.graph.util.Dimension2DFloat;
import com.bw.graph.util.InsetsFloat;

import org.jetbrains.annotations.NotNull;

import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.RenderingHints;

/**
 * Graph configuration.
 */
public class GraphConfiguration {

    /**
     * Creates a new graph configuration.
     */
    public GraphConfiguration() {
        setAntialiasing( true );
        setFractionalMetrics(true);
        setStrokeControlPure(true);
    }

    /**
     * Size of connector visuals.
     */
    public float _connectorSize = 5;

    /**
     * Size of state corners.
     */
    public float _stateCornerArcSize = 20;

    /**
     * Maximum distance to a visual.
     */
    // TODO: Needs to be adapted to screen resolution.
    public float _selectMaxDistance = 10;

    /**
     * Maximal quadratic distance that a visual "snaps" into position during dragging.
     */
    public float _snapMaxSquaredDistance = 10 * 10;

    /**
     * The minimal dimension of s sub-model-box inside the parent visual.
     */
    public Dimension2DFloat _innerModelBoxMinDimension = new Dimension2DFloat(200, 200);

    /**
     * Insets of the sub-model-box inside the parent visual.
     */
    public InsetsFloat _innerModelBoxInsets = new InsetsFloat(20, 10, 10, 10);

    /**
     * Graph use buffering for complex figures.
     */
    public boolean _buffered = false;

    private Object _renderingHint_Antialias;
    private Object _renderingHint_FractionalMetrics;
    private Object _renderingHint_StrokeControl;


    /**
     * Sets ANTIALIASING to ON
     */
    public void setAntialiasing(boolean on) {
        this._renderingHint_Antialias = on ? RenderingHints.VALUE_ANTIALIAS_ON : RenderingHints.VALUE_ANTIALIAS_OFF;
    }

    /**
     * Sets FRACTIONALMETRICS to ON
     */
    public void  setFractionalMetrics( boolean on) {
        this._renderingHint_FractionalMetrics = on ? RenderingHints.VALUE_FRACTIONALMETRICS_ON : RenderingHints.VALUE_FRACTIONALMETRICS_OFF;
    }

    /**
     * Sets StrokeControl to PURE
     */
    public void setStrokeControlPure(boolean pure) {
        this._renderingHint_StrokeControl = pure ? RenderingHints.VALUE_STROKE_PURE : RenderingHints.VALUE_STROKE_NORMALIZE;
    }

    /**
     * Installs a wheel-listener that zooms by mouse-wheel if Meta/Ctrl-Key is hold.
     */
    public boolean _zoomByMetaMouseWheelEnabled = true;

    /**
     * The current scale of the graph.
     */
    public float _scale = 1f;

    /**
     * Background for the graph.
     */
    public Paint _graphBackground;

    /**
     * Factor for rounding floats.
     */
    public float _precisionFactor = 10 * 10 * 10;

    public void initGraphics(@NotNull Graphics2D g2) {

        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, this._renderingHint_Antialias);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, this._renderingHint_FractionalMetrics);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, this._renderingHint_StrokeControl);

    }
}
