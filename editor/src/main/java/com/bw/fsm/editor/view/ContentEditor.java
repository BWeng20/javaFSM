package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.Editor;
import com.bw.graph.editor.action.EditAction;

import javax.swing.JComponent;
import java.awt.Graphics2D;

/**
 * Editor for the content of a state, shown in a dialog.
 */
class ContentEditor implements Editor<JComponent> {

    private final ScxmlDocument document;
    private final StateNode state;
    private ContentForm form;

    ContentEditor(ScxmlDocument document, StateNode state) {
        this.document = document;
        this.state = state;
    }

    @Override
    public boolean isInPlace() {
        return false;
    }

    @Override
    public JComponent getEditor() {
        form = new ContentForm(state, document.getContent(state));
        return form;
    }

    @Override
    public EditAction endEdit(VisualModel model, Graphics2D g2) {
        return new ChangeContentAction(state, form.getContent());
    }

    @Override
    public void cancelEdit() {
        // Nothing was changed
    }
}
