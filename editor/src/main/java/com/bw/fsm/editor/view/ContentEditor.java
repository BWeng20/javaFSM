package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.Editor;
import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.UnknownNullability;

import javax.swing.JComponent;
import java.awt.Graphics2D;

/**
 * Editor for the content of a state, shown in a dialog.
 */
class ContentEditor implements Editor<JComponent> {

    private final ScxmlDocument document;
    private final StateNode state;
    private @UnknownNullability ContentForm form;

    ContentEditor(@NotNull ScxmlDocument document, @NotNull StateNode state) {
        this.document = document;
        this.state = state;
    }

    @Override
    public boolean isInPlace() {
        return false;
    }

    @Override
    public @NotNull String getTitle() {
        return ContentForm.getTitle(state);
    }

    @Override
    public @NotNull JComponent getEditor() {
        form = new ContentForm(state, document.getContent(state));
        return form;
    }

    @Override
    public @NotNull EditAction endEdit(@NotNull VisualModel model, @NotNull Graphics2D g2) {
        return new ChangeContentAction(state, form.getContent());
    }

    @Override
    public void cancelEdit() {
        // Nothing was changed
    }
}
