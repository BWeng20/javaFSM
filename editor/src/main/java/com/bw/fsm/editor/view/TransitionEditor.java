package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.TransitionNode;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.Editor;
import com.bw.graph.editor.action.EditAction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.UnknownNullability;

import javax.swing.JComponent;
import java.awt.Graphics2D;

/**
 * Editor for the properties of a transition, shown in a dialog.
 */
class TransitionEditor implements Editor<JComponent> {

    private final TransitionNode transition;
    private final ScxmlDocument document;
    private @UnknownNullability TransitionForm form;

    TransitionEditor(@NotNull TransitionNode transition, @NotNull ScxmlDocument document) {
        this.transition = transition;
        this.document = document;
    }

    @Override
    public boolean isInPlace() {
        return false;
    }

    @Override
    public @NotNull String getTitle() {
        return "Edit Transition";
    }

    @Override
    public @NotNull JComponent getEditor() {
        form = new TransitionForm(transition.getData(), document.getContent(transition), document.getStateIds());
        return form;
    }

    @Override
    public @NotNull EditAction endEdit(@NotNull VisualModel model, @NotNull Graphics2D g2) {
        return new ChangeTransitionAction(transition, form.getData(), form.getContent());
    }

    @Override
    public void cancelEdit() {
        // Nothing was changed
    }
}
