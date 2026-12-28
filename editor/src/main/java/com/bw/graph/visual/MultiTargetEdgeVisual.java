package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;

/**
 * Visualize an edges to multiple targets.<br>
 */
public class MultiTargetEdgeVisual extends EdgeVisual {
    /**
     * The target edges
     */
    protected List<SingleTargetEdgeVisual> _edgeVisuals = new ArrayList<>();

    /**
     * The source connector.
     */
    protected ConnectorVisual _source;

    /**
     * Constructur to be used by inheritances.
     *
     * @param id The Identification, can be null.
     */
    protected MultiTargetEdgeVisual(@Nullable Object id, @NotNull GraphConfiguration configuration,
                                    @NotNull DrawStyle style) {
        super(id, configuration, style);
    }

    /**
     * Creates a new Edge Visual.
     *
     * @param id      The Identification, can be null.
     * @param source  The start connector.
     * @param targets The end connectors.
     */
    public MultiTargetEdgeVisual(@Nullable Object id, @NotNull ConnectorVisual source,
                                 @NotNull Collection<ConnectorVisual> targets,
                                 @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        super(id, configuration, style);
        _source = source;
        targets.forEach(this::addTarget);

    }

    /**
     * Adds a target connector (and creates an edge for it).
     *
     * @param connectorVisual The connector to add.
     */
    public void addTarget(@NotNull ConnectorVisual connectorVisual) {
        SingleTargetEdgeVisual singleEdgeVisual = new SingleTargetEdgeVisual(null, _source, connectorVisual, _configuration, _style);
        singleEdgeVisual.setParentEdge(this);
        _edgeVisuals.add(singleEdgeVisual);
    }

    /**
     * Gets the edges to the single targets.
     *
     * @return The edges, possibly empty, but never null.
     */
    public @NotNull List<SingleTargetEdgeVisual> getEdges() {
        return Collections.unmodifiableList(_edgeVisuals);
    }

    /**
     * Draws the edge. Edges itself are not relative to parent visuals.
     *
     * @param g2 The graphics context
     */
    @Override
    public void draw(@NotNull Graphics2D g2) {
        for (SingleTargetEdgeVisual edgeVisual : _edgeVisuals)
            edgeVisual.draw(g2);
    }

    @Override
    public @Nullable DrawPrimitive<JComponent> getEditablePrimitiveAt(float x, float y) {
        return null;
    }

    @Override
    protected void updateBounds(@Nullable Graphics2D graphics) {
        Rectangle2D.Float bounds = null;
        for (SingleTargetEdgeVisual edgeVisual : _edgeVisuals) {
            Rectangle2D.Float edgeBounds = edgeVisual.getAbsoluteBounds2D(graphics);
            if (bounds == null)
                bounds = edgeBounds;
            else
                bounds.add(edgeBounds);
        }
        if (bounds == null)
            super.updateBounds(graphics);
        else
            _absoluteBounds.setRect(bounds);
    }

    @Override
    public void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2) {
        _edgeVisuals.forEach(ev -> ev.toSVG(sw, g2));
    }

    @Override
    public void dispose() {
        _edgeVisuals.forEach(Visual::dispose);
        _edgeVisuals.clear();
        super.dispose();
    }

    /**
     * Checks if a point is inside the area of the visual.
     *
     * @param x X position.
     * @param y Y position.
     * @return true if (x,y) is inside the visual.
     */
    public boolean containsPoint(float x, float y) {
        return _edgeVisuals.stream()
                .anyMatch(ev -> ev.containsPoint(x, y));
    }

    @Override
    public @NotNull List<DrawPrimitive<JComponent>> getPrimitives() {
        return Collections.emptyList();
    }

    @Override
    public @Nullable ConnectorVisual getSourceConnector() {
        return _edgeVisuals.isEmpty() ? null : _edgeVisuals.getFirst()._sourceConnector;
    }

    /**
     * Gets the connectors at target side.
     *
     * @return The connector or null.
     */
    public @NotNull List<ConnectorVisual> getTargetConnectors() {
        List<ConnectorVisual> targets = new ArrayList<>(_edgeVisuals.size());
        for (SingleTargetEdgeVisual edgeVisual : _edgeVisuals)
            targets.add(edgeVisual._targetConnector);
        return targets;
    }

    /**
     * Gets the source visual.
     *
     * @return The source visual or null.
     */
    public @Nullable Visual getSourceVisual() {
        return _edgeVisuals.isEmpty() ? null : _edgeVisuals.getFirst()
                .getSourceVisual();
    }

    /**
     * Gets the target visuals.
     *
     * @return The target visual or null.
     */
    public @NotNull List<Visual> getTargetVisuals() {
        List<Visual> targets = new ArrayList<>(_edgeVisuals.size());
        for (SingleTargetEdgeVisual edgeVisual : _edgeVisuals) {
            Visual v = edgeVisual._targetConnector.getParentVisual();
            if (v != null)
                targets.add(v);
        }
        return targets;
    }

    /**
     * Checks if {@link #getSourceVisual()} or {@link #getTargetVisuals()} is/contains v.
     *
     * @param v The visual to check for.
     * @return true if the visual is the target- or source-visual.
     */
    public boolean isConnectedTo(@Nullable Visual v) {
        if (v != null && !_edgeVisuals.isEmpty()) {
            return _edgeVisuals.getFirst()
                    .getSourceVisual() == v || _edgeVisuals.stream()
                    .anyMatch(s -> s.getTargetVisuals()
                            .contains(v));
        }
        return false;
    }

    /**
     * Gets connector for visual.
     *
     * @param v The visual to check for.
     * @return The connector or null.
     */
    public @Nullable ConnectorVisual getConnector(@Nullable Visual v) {
        return _edgeVisuals.stream()
                .filter(ev -> ev.getTargetVisuals()
                        .contains(v))
                .map(ev -> ev._targetConnector)
                .findAny()
                .orElse(null);
    }

    /**
     * Gets the control points of the edge.
     *
     * @return The list of control points, possibly empty, but never null.
     */
    public @NotNull List<PathControlVisual> getControlPoints() {
        final List<PathControlVisual> l = new ArrayList<>();
        _edgeVisuals.forEach(v -> l.addAll(v.getControlPoints()));
        return l;
    }

    /**
     * Gets the edge visuals.
     *
     * @return The collection of associated visuals.
     */
    @Override
    public @NotNull List<Visual> getVisuals() {
        if (!_edgeVisuals.isEmpty()) {
            List<Visual> v = new ArrayList<>();
            v.add(_edgeVisuals.getFirst()._sourceConnector);
            _edgeVisuals.forEach(ev ->
            {
                if (ev._targetConnector != null)
                    v.add(ev._targetConnector);
                v.addAll(ev._controlVisual);
            });
            return v;
        } else
            return Collections.emptyList();
    }


    /**
     * Sets Bit Flags.<br>
     * Specific handling for "SELECTED".
     *
     * @param flags Flag bits to add.
     */
    @Override
    public void setFlags(int flags) {
        super.setFlags(flags);
        if ((flags & VisualFlags.SELECTED) != 0) {
            _edgeVisuals.forEach(v -> v.setFlags(flags));
        }
    }

    /**
     * Clears Bit Flags.<br>
     * Specific handling for "SELECTED".
     *
     * @param flags Flag bits to clear.
     */
    @Override
    public void clearFlags(int flags) {
        super.clearFlags(flags);
        if ((flags & VisualFlags.SELECTED) != 0) {
            _edgeVisuals.forEach(v -> v.clearFlags(flags));
        }
    }

}
