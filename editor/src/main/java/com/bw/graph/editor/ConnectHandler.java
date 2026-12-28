package com.bw.graph.editor;

import com.bw.graph.visual.Visual;

/**
 * Connects two visuals after the user has drawn a line between them.
 */
public interface ConnectHandler {

    /**
     * True if a line can start at the visual.
     */
    boolean isSource(Visual visual);

    /**
     * True if a line can end at the visual.
     */
    boolean isTarget(Visual visual);

    /**
     * Called if the line was finished.
     *
     * @param source The visual where the line starts.
     * @param target The visual where the line ends. Can be the source.
     */
    void connect(Visual source, Visual target);
}
