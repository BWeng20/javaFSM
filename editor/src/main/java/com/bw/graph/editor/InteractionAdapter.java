package com.bw.graph.editor;

import com.bw.graph.visual.Visual;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Listener to monitor user interactions with graph components
 */
public class InteractionAdapter implements InteractionListener {

    /**
     * Creates a new instance.
     */
    public InteractionAdapter() {

    }

    /**
     * Some visual was selected.
     *
     * @param visual The selected visual.
     */
    @Override
    public void selected(@NotNull Visual visual) {
    }

    @Override
    public void deselected(@NotNull Visual visual) {
    }


    @Override
    public void hierarchyChanged() {
    }

    @Override
    public void mouseDragging(@Nullable Visual visual) {
    }

    @Override
    public void mouseOver(@Nullable Visual visual) {
    }

}
