package com.bw.graph.visual;

import com.bw.graph.DrawStyle;
import com.bw.graph.GraphConfiguration;
import com.bw.graph.editor.Editor;
import com.bw.graph.editor.action.EditAction;
import com.bw.graph.editor.action.MoveAction;
import com.bw.graph.primitive.DrawPrimitive;
import com.bw.graph.util.Dimension2DFloat;
import com.bw.svg.SVGWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Objects;
import javax.swing.JComponent;

/**
 * A visual representation in the graph.
 */
public abstract class Visual {
    /**
     * Identification object from caller. Can be null.
     */
    protected @Nullable Object _id;

    /**
     * Name for UI. If null, string-representation of {@link #_id} is used.<br>
     * Can be used of the id is not suitable for UI.
     *
     * @see #getDisplayName()
     */
    protected @Nullable String _displayName;

    /**
     * Combination of flag bits.
     */
    protected int _flags;

    /**
     * The preferred dimension of the visual.
     */
    protected @Nullable Dimension2DFloat _dimension;

    /**
     * Absolute base position of the visual.
     */
    protected Point2D.Float _absolutePosition = new Point2D.Float(0, 0);

    /**
     * Drag start position.
     */
    protected Point2D.Float _startDragAbsolutePosition = new Point2D.Float(0, 0);

    /**
     * The absolute bounds of the visual.<br>
     * These bounds are lazy calculated and updated. The bounds may extend the {@link #_absolutePosition} in all directions.
     * The resulting bounds result from the absolute {@link #_absolutePosition} and
     * the combined dimension of the content. But implementations may choose other options. See {@link #updateBounds(Graphics2D)}.
     */
    protected Rectangle2D.Float _absoluteBounds = new Rectangle2D.Float(0, 0, -1, -1);

    /**
     * The drawing configuration to use for painting and size calculations.
     */
    protected GraphConfiguration _configuration;

    /**
     * The drawing style to use for painting and size calculations.
     */
    protected DrawStyle _style;

    /**
     * The main editor for this visual.
     */
    protected @Nullable Editor<JComponent> _editor;

    /**
     * True if offscreen buffers needs to be updated.
     */
    protected boolean _offscreenBuffersInvalid = false;

    /**
     * In case the visual is bound to some other visual.
     */
    protected @Nullable Visual _parent;

    /**
     * Visual priority (higher values: nearer to user).
     */
    protected int _vPriority;

    /**
     * Create a new empty visual.
     *
     * @param id The identification. Can be null.
     */
    protected Visual(@Nullable Object id, @NotNull GraphConfiguration configuration, @NotNull DrawStyle style) {
        Objects.requireNonNull(configuration);
        this._id = id;
        this._configuration = configuration;
        this._style = style;
        this._flags = VisualFlags.ALWAYS;
    }

    /**
     * Sets the parent visual.
     *
     * @param parent The parent or null
     */
    public void setParentVisual(@Nullable Visual parent) {
        _parent = parent;
    }

    /**
     * Get parent visual.
     *
     * @return The parent visual or null.
     */
    public @Nullable Visual getParentVisual() {
        return _parent;
    }


    /**
     * Sets the diplay name.
     *
     * @param displayName The display-name or null to restore default behaviour.
     * @see #getDisplayName()
     */
    public void setDisplayName(@Nullable String displayName) {
        this._displayName = displayName;
    }

    /**
     * Draw the visual.
     *
     * @param g2 The Graphics context
     */
    public void draw(@NotNull Graphics2D g2) {
        g2.translate(_absolutePosition.x, _absolutePosition.y);
        try {
            drawRelative(g2);
            _offscreenBuffersInvalid = false;
        } finally {
            g2.translate(-_absolutePosition.x, -_absolutePosition.y);
        }
    }


    /**
     * Draw the visual with graphics context moved to absolute base position.<br>
     * If a sub-model is set, the area described by {@link GraphConfiguration#_innerModelBoxInsets} and {@link GraphConfiguration#_innerModelBoxMinDimension} shall be spared,
     * as this area will be over-drawn by {@link #draw(Graphics2D)}.
     *
     * @param g2 The Graphics context
     */
    protected abstract void drawRelative(@NotNull Graphics2D g2);

    /**
     * Checks if a point is inside the area of the visual.
     *
     * @param x X position.
     * @param y Y position.
     * @return true if (x,y) is inside the visual.
     */
    public boolean containsPoint(float x, float y) {
        if (_absoluteBounds.width < 0)
            updateBounds(null);

        float maxDiff = getConfiguration()._selectMaxDistance;
        return ((x + maxDiff) >= _absoluteBounds.x &&
                (y + maxDiff) >= _absoluteBounds.y &&
                (x - maxDiff) < _absoluteBounds.x + _absoluteBounds.width &&
                (y - maxDiff) < _absoluteBounds.y + _absoluteBounds.height);
    }

    /**
     * Updates {@link #_absoluteBounds}.
     *
     * @param graphics The graphics context to use for calculations.
     */
    protected abstract void updateBounds(@Nullable Graphics2D graphics);

    /**
     * Starts drag. Base implementations handles undo action.
     *
     * @param x Absolute X ordinate where dragging started.
     * @param y Absolute Y ordinate where dragging started.
     */
    public void startDrag(float x, float y) {
        _startDragAbsolutePosition.x = _absolutePosition.x;
        _startDragAbsolutePosition.y = _absolutePosition.y;
    }

    /**
     * Ends drag. Base implementations handles undo action.
     *
     * @return Edit Action of null.
     */
    public @Nullable EditAction endDrag() {
        if (_startDragAbsolutePosition.x != _absolutePosition.x ||
                _startDragAbsolutePosition.y != _absolutePosition.y) {

            return new MoveAction(this, _startDragAbsolutePosition, _absolutePosition);
        }

        return null;
    }


    /**
     * Checks if the size is changed instead of the position if a drag starts at a point.
     */
    public boolean isResizedAt(float x, float y) {
        return false;
    }

    /**
     * Gets how far the visual can be dragged to the left and upwards.
     *
     * @param g2 The graphics context for calculations.
     */
    public @NotNull Point2D.Float getDragSpace(@NotNull Graphics2D g2) {
        Rectangle2D.Float bounds = getAbsoluteBounds2D(g2);
        return new Point2D.Float(bounds.x, bounds.y);
    }

    /**
     * Drags the visual by some delta.
     * Base implementation moves the position by the given delta.
     *
     * @param x The X-Delta to move.
     * @param y The Y-Delta to move.
     */
    public void dragBy(float x, float y) {
        if (x != 0 || y != 0) {
            setModified();
            _absolutePosition.x += x;
            _absolutePosition.y += y;
            _absoluteBounds.x += x;
            _absoluteBounds.y += y;
        }
    }

    /**
     * Triggers the re-calculation of bounds on next paint.
     */
    public void resetBounds() {
        _absoluteBounds.width = -1;
    }

    /**
     * Gets the bounds of the visual.
     *
     * @param g2 The Graphic context to use for calculations. Will not be modified.
     * @return The bounds in absolute coordinates, never null.
     */
    public @NotNull Rectangle2D.Float getAbsoluteBounds2D(@Nullable Graphics2D g2) {
        if (_absoluteBounds.width < 0 && g2 != null) {
            updateBounds(g2);
        }
        return new Rectangle2D.Float(_absoluteBounds.x, _absoluteBounds.y, _absoluteBounds.width, _absoluteBounds.height);
    }

    /**
     * Sets Bit Flags.
     *
     * @param flags Flag bits to add.
     */
    public void setFlags(int flags) {
        if ((flags | this._flags) != this._flags) {
            this._flags |= flags;
            invalidateBuffers();
        }
    }

    /**
     * Checks if some (combination of) flag(s) are set.
     *
     * @param flags Bitwise combination of flags.
     * @return true if all bits in the argument are set.
     */
    public boolean isFlagSet(int flags) {
        return (this._flags & flags) == flags;
    }


    /**
     * Clears some (combination of) flag(s).
     *
     * @param flags Flag bits to clear.
     */
    public void clearFlags(int flags) {
        if ((this._flags & flags) != 0) {
            this._flags &= ~flags;
            invalidateBuffers();
        }
    }

    /**
     * Gets the current flags.
     *
     * @return Bitwise combination of flag-bits.
     */
    public int getFlags() {
        return _flags;
    }

    /**
     * Get the style.
     *
     * @return The style or null.
     */
    public @NotNull DrawStyle getStyle() {
        return _style;
    }

    /**
     * Sets the base position.<br>
     * Doesn't set dirty as this method is used to set up the visual.
     *
     * @param pt     The point.
     * @param bounds The absolute bounds to set or null.
     */
    public void setAbsolutePosition(@NotNull Point2D.Float pt, @Nullable Rectangle2D.Float bounds) {
        setAbsolutePosition(pt.x, pt.y, bounds);
    }

    /**
     * Sets the base position.
     *
     * @param x      The new X ordinate.
     * @param y      The new Y ordinate.
     * @param bounds The new absolute bounds or null.
     */
    public void setAbsolutePosition(float x, float y, @Nullable Rectangle2D.Float bounds) {
        if (_absolutePosition.x != x || _absolutePosition.y != y ||
                (bounds != null && !_absoluteBounds.equals(bounds))) {
            setModified();
            if (bounds == null) {
                _absoluteBounds.x += x - _absolutePosition.x;
                _absoluteBounds.y += y - _absolutePosition.y;
            } else {
                _absoluteBounds.setRect(bounds);
            }
            _absolutePosition.x = x;
            _absolutePosition.y = y;
        }
    }

    /**
     * Gets the absolute base position.
     *
     * @return pt The base Point in absolute coordinates.
     */
    public @NotNull Point2D.Float getAbsolutePosition() {
        return new Point2D.Float(_absolutePosition.x, _absolutePosition.y);
    }

    /**
     * Gets the absolute base position.
     *
     * @param pt The Point to set.
     */
    public void getAbsolutePosition(@NotNull Point2D.Float pt) {
        pt.x = _absolutePosition.x;
        pt.y = _absolutePosition.y;
    }

    /**
     * Gets the main editor of this visual.
     * Primitives in this visual may have separate editors.
     *
     * @return The editor or null.
     */
    public @Nullable Editor<JComponent> getEditor() {
        return _editor;
    }

    /**
     * Sets the main editor of this visual.
     *
     * @param editor The Editor ot null.
     */
    public void setEditor(@Nullable Editor<JComponent> editor) {
        _editor = editor;
    }

    /**
     * Gets the primitive at the absolute position.
     *
     * @param x The x ordinate.
     * @param y The y ordinate.
     * @return The found primitive or null.
     */
    public abstract @Nullable DrawPrimitive<JComponent> getEditablePrimitiveAt(float x, float y);

    /**
     * Get bounds of primitive according to style and alignment.
     *
     * @param g2        The graphics context.
     * @param primitive The primitive to measure.
     * @return The bounds or null.
     */
    public @Nullable Rectangle2D.Float getAbsoluteBoundsOfPrimitive(@Nullable Graphics2D g2, @Nullable DrawPrimitive<JComponent> primitive) {
        if (_absoluteBounds.width < 0)
            updateBounds(g2);

        if (primitive != null) {
            Dimension2DFloat dim = new Dimension2DFloat(_absoluteBounds);
            final Point2D.Float pt = getAlignmentOffset(g2, primitive, dim, new Point2D.Float());
            pt.x += _absolutePosition.x;
            pt.y += _absolutePosition.y;
            return primitive.getBounds2D(pt, g2);
        }
        return null;
    }

    /**
     * Helper to get an aligned position according to alignment mode.
     *
     * @param g2        The graphics context to use for dimension calculations.
     * @param primitive The primitive.
     * @param dimension The dimension of the target box to align in.
     * @param pt        The point to store the result.
     * @return The aligned base point or null if {@link com.bw.graph.Alignment#Hidden}. Always same as pt if not null.
     * @see DrawPrimitive#getAlignment()
     */
    protected @Nullable Point2D.Float getAlignmentOffset(@Nullable Graphics2D g2,
                                                         @NotNull DrawPrimitive<JComponent> primitive,
                                                         @NotNull Dimension2DFloat dimension, @NotNull Point2D.Float pt) {
        switch (primitive.getAlignment()) {
            case Left:
                pt.x = 0;
                break;
            case Center: {
                Dimension2DFloat dim = primitive.getDimension(g2);
                pt.x = (dimension._width - dim._width) / 2f - 1;
            }
            break;
            case Right: {
                Dimension2DFloat dim = primitive.getDimension(g2);
                pt.x = dimension._width - dim._width;
            }
            break;
            case Hidden:
                return null;
        }
        pt.y = 0;
        return pt;
    }

    /**
     * Marks the visual for internal repaint.
     * The visual itself can't trigger a repaint to the drawing surface, this needs to be done
     * by caller. "invalidateBuffers" will force invalidation of any offscreen-buffers for the next draw cycle.
     */
    public void invalidateBuffers() {
        _offscreenBuffersInvalid = true;
    }

    /**
     * Writes the visual as SVG to the writer.
     *
     * @param sw The Writer to write to.
     * @param g2 The graphics context - only for calculation. Must not be modified in any way.
     */
    public abstract void toSVG(@NotNull SVGWriter sw, @NotNull Graphics2D g2);

    /**
     * Gets the Id of the visual
     *
     * @return The id.
     */
    public @Nullable Object getId() {
        return _id;
    }

    /**
     * Set the identification.
     *
     * @param id The identification Object.
     */
    public void setId(@Nullable Object id) {
        this._id = id;
    }

    /**
     * Dispose all resources.
     */
    public void dispose() {
        _id = null;
        _configuration = null;
        _style = null;
    }

    /**
     * Sets the preferred dimension.<br>
     * If no preferred dimension is set, the dimension of the visual is calculated from its contents.
     *
     * @param dimension The dimension or null to reset to calculated dimension.
     */
    public void setPreferredDimension(@Nullable Dimension2DFloat dimension) {
        if (dimension == null) {
            if (this._dimension != null) {
                this._dimension = null;
                resetBounds();
                invalidateBuffers();
            }
        } else
            setPreferredDimension(dimension._width, dimension._height);
    }

    /**
     * Sets the preferred dimension.
     *
     * @param width  The width.
     * @param height The height.
     */
    public void setPreferredDimension(float width, float height) {
        if (_dimension == null || _dimension._width != width || _dimension._height != height) {
            setModified();
            this._dimension = new Dimension2DFloat(width, height);
            resetBounds();
            invalidateBuffers();
        }
    }

    /**
     * Gets the preferred dimension or null.
     *
     * @return The dimension or null.
     */
    public @Nullable Dimension2DFloat getPreferredDimension() {
        return _dimension;
    }

    /**
     * Get the GraphConfiguration.
     *
     * @return the GraphConfiguration
     */
    public @NotNull GraphConfiguration getConfiguration() {
        return _configuration;
    }

    /**
     * Get DrawStyle
     *
     * @return The style.
     */
    public @NotNull DrawStyle getDrawStyle() {
        return _style;
    }


    /**
     * Sets modified status.
     */
    public void setModified() {
        setFlags(VisualFlags.MODIFIED);
    }

    /**
     * Checks if the visual itself or the inner model was modified
     *
     * @return true if modified.
     */
    public boolean isModified() {
        return isFlagSet(VisualFlags.MODIFIED);
    }

    @Override
    public String toString() {
        return String.valueOf(_id);
    }

    /**
     * Gets the first primitive with the specified class oder super-class.
     *
     * @param primitiveClass The class to search for.
     * @param <T>            The type of the class.
     * @return The primitive or null.
     */
    public <T extends DrawPrimitive<JComponent>> @Nullable T getPrimitiveOf(@NotNull Class<T> primitiveClass) {
        for (DrawPrimitive<JComponent> primitive : getPrimitives()) {
            if (primitiveClass.isInstance(primitive))
                return primitiveClass.cast(primitive);
        }
        return null;
    }

    /**
     * Provides list of all primitives.
     *
     * @return The list of primitives. Possibly empty but never null.
     */
    public abstract @NotNull List<DrawPrimitive<JComponent>> getPrimitives();

    /**
     * Gets the display name.
     * If {@link #_displayName} is null, the string representation of {@link #_id} is returned.
     *
     * @return The display name.
     * @see #setDisplayName(String)
     * @see #_displayName
     */
    public @NotNull String getDisplayName() {
        return _displayName == null ? String.valueOf(getId()) : _displayName;
    }

    /**
     * Get the shape connectors are placed on.
     * The shape coordinates must be specified visual relative.
     *
     * @return The shape or null.
     */
    public @Nullable Shape getConnectorShape() {
        return null;
    }

    /**
     * Get the sub-visual at the absolute point. Returns this visual if no better match was found.
     *
     * @param x Model absolut x
     * @param y Model absolut y
     * @return The visual.
     */
    public @NotNull Visual getVisualAt(float x, float y) {
        return this;
    }

    /**
     * Gets the visual order priority as seen from user.
     *
     * @return the value. Higher values means nearer to user.
     */
    public int getVisualPriority() {
        return _vPriority;
    }
}
