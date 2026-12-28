package com.bw.graph.editor;

import com.bw.graph.visual.Visual;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Listener to monitor user interactions with graph components
 */
public interface InteractionListener {
    /**
     * Some visual was selected.
     *
     * @param visual The selected visual.
     */
    void selected(@NotNull Visual visual);

    /**
     * A visual was explicitly de-selected without replacement.
     *
     * @param visual The de-selected visual.
     */
    void deselected(@NotNull Visual visual);


    /**
     * Some sub-model was entered or left.
     */
    void hierarchyChanged();


    /**
     * Mouse is dragging a visual.
     *
     * @param visual The dragged visual.
     */
    void mouseDragging(@Nullable Visual visual);

    /**
     * Mouse is over some visual.
     *
     * @param visual The visual or null if mouse is not on top of a visual.
     */
    void mouseOver(@Nullable Visual visual);

}
