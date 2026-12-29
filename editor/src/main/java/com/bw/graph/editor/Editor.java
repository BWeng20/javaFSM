package com.bw.graph.editor;

import com.bw.graph.VisualModel;
import com.bw.graph.editor.action.EditAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Graphics2D;

/**
 * Editor to in-place edit of DrawPrimitives and associated data models.<br>
 */
public interface Editor<C> {

    /**
     * Can the editor be used in-place.
     *
     * @return true if the component shall be shown in-place.
     */
    boolean isInPlace();

    /**
     * Gets the title of the dialog. Only used if the editor is not shown in-place.
     */
    default @NotNull String getTitle() {
        return "";
    }

    /**
     * Gets the editor component.
     *
     * @return The editor component, with preset data.
     */
    @NotNull C getEditor();

    /**
     * Ends and commits edit.
     * Also updates the containing visual if needed, e.g. adapts layouts.
     *
     * @param model The model.
     * @param g2    Graphics context for calculations.
     * @return The edit action of the edit.
     */
    @Nullable EditAction endEdit(@NotNull VisualModel model, @NotNull Graphics2D g2);

    /**
     * Aborts edit.
     */
    void cancelEdit();
}
