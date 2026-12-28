package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateType;

import org.jetbrains.annotations.NotNull;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;

/**
 * Input fields for a new state.
 */
class StateForm extends JPanel {

    private final JTextField name = new JTextField(20);
    private final JComboBox<StateType> type;

    /**
     * @param types The possible types, the first one is selected.
     */
    StateForm(@NotNull List<StateType> types) {
        super(new GridBagLayout());
        type = new JComboBox<>(types.toArray(StateType[]::new));
        addRow(0, "Name", name);
        addRow(1, "Type", type);
    }

    private void addRow(int row, @NotNull String text, @NotNull JComponent field) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = row;
        gc.anchor = GridBagConstraints.LINE_START;
        gc.insets = new Insets(2, 0, 2, 5);
        add(label, gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        add(field, gc);
    }

    /**
     * Shows the form in a dialog.
     *
     * @return False if the dialog was cancelled.
     */
    boolean showDialog(@NotNull Component parent) {
        JOptionPane pane = new JOptionPane(this, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION) {
            @Override
            public void selectInitialValue() {
                super.selectInitialValue();
                name.requestFocusInWindow();
            }
        };
        JDialog dialog = pane.createDialog(parent, "New State");
        dialog.setVisible(true);
        dialog.dispose();
        return Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue());
    }

    @NotNull String getStateName() {
        return name.getText().trim();
    }

    @NotNull StateType getType() {
        return (StateType) type.getSelectedItem();
    }
}
