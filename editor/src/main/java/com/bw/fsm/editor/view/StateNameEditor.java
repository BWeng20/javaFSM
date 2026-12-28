package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;
import com.bw.graph.VisualModel;
import com.bw.graph.editor.Editor;
import com.bw.graph.editor.action.EditAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

import javax.swing.JComponent;
import javax.swing.JTextField;
import java.awt.Graphics2D;

/**
 * In-place editor for the name of a state.
 */
class StateNameEditor implements Editor<JComponent> {

    private final StateNode state;
    private @UnknownNullability JTextField field;

    StateNameEditor(@NotNull StateNode state) {
        this.state = state;
    }

    @Override
    public boolean isInPlace() {
        return true;
    }

    @Override
    public @NotNull JComponent getEditor() {
        field = new JTextField(state.getDisplayName());
        field.selectAll();
        return field;
    }

    @Override
    public @Nullable EditAction endEdit(@NotNull VisualModel model, @NotNull Graphics2D g2) {
        String newName = field.getText().trim();
        return newName.equals(state.getDisplayName()) ? null : new RenameStateAction(state, newName);
    }

    @Override
    public void cancelEdit() {
        // Nothing was changed
    }
}
