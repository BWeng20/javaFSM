package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Base of Edge Visuals.
 */
public abstract class EdgeVisual extends VisualContainer {
    /**
     * Initializes the new Edge Visual.
     *
     * @param id The id or null.
     */
    public EdgeVisual(@Nullable Object id, @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(id, configuration, style);
    }

    @Override
    protected void drawRelative(@NotNull Graphics2D g2) {
        // Nothing to do, edge is drawn in "draw" above as not relative.
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
        _absoluteBounds.x = _absolutePosition.x;
        _absoluteBounds.y = _absolutePosition.y;
        _absoluteBounds.width = 0;
        _absoluteBounds.height = 0;
    }

    /**
     * The bounds of an edge depend on the connected visuals, so they are never buffered.
     */
    @Override
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        updateBounds(g2);
        return super.getAbsoluteBounds2D(g2);
    }

    @Override
    public void dragBy(float x, float y) {
    }

    /**
     * Gets the source visual.
     *
     * @return The source visual or null.
     */
    public abstract @Nullable Visual getSourceVisual();

    /**
     * Gets the target visual. Same as {@link #getTargetConnectors()} and {@link ConnectorVisual#getParentVisual()}
     *
     * @return The list of target visuals. Possibly empty, but never null.
     */
    public abstract @NotNull List<Visual> getTargetVisuals();

    /**
     * Gets the connectors for target sides.
     *
     * @return The connectors. Possibly empty, but never null.
     */
    public abstract @NotNull List<ConnectorVisual> getTargetConnectors();

    /**
     * Checks if {@link #getSourceVisual()} or {@link #getTargetVisuals()} is/contains v.
     *
     * @param v The visual to check for.
     * @return true if the visual is the target- or source-visual.
     */
    public abstract boolean isConnectedTo(@Nullable Visual v);

    /**
     * Gets connector for visual.
     *
     * @param v The visual to check for.
     * @return The connector or null.
     */
    public abstract @Nullable ConnectorVisual getConnector(@Nullable Visual v);

    /**
     * Gets the connector at source side.
     *
     * @return The connector or null.
     */
    public abstract @Nullable ConnectorVisual getSourceConnector();

    /**
     * Gets the parent edge if this edge is part of a multi-edge.
     *
     * @return The parent edge or null
     */
    public @Nullable EdgeVisual getParentEdge() {
        return (EdgeVisual) _parent;
    }

    /**
     * Sets the parent edge if this edge is part of a multi-edge.
     *
     * @param edge The parent edge or null
     */
    public void setParentEdge(@Nullable EdgeVisual edge) {
        _parent = edge;
    }
}
