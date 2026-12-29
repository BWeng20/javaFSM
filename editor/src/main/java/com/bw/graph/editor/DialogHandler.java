package com.bw.graph.editor;

import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;

/**
 * Handles editor dialogs.
 */
public interface DialogHandler {
    /**
     * Opens the editor dialog.
     *
     * @param graph      The graph panel.
     * @param title      The title of the dialog.
     * @param editor     The editor component to show.
     * @param endEdit    The "ok" callback.
     * @param cancelEdit The "cancel" callback.
     */
    void openEditor(@NotNull GraphPane graph, @NotNull String title, @NotNull JComponent editor,
                    @NotNull Runnable endEdit, @NotNull Runnable cancelEdit);

    /**
     * Close the editor dialog.
     */
    void closeEditor();
}
