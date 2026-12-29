package com.bw.graph.editor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Default Dialog Handler, using a JDialog.
 */
public class DefaultDialogHandler implements DialogHandler {
    /**
     * Creates a new Handler.
     */
    public DefaultDialogHandler() {

    }

    private @Nullable JDialog _dialog;

    @Override
    public void openEditor(@NotNull GraphPane graph, @NotNull String title, @NotNull JComponent editor,
                           @NotNull Runnable endEdit, @NotNull Runnable cancelEdit) {
        if (_dialog != null)
            closeEditor();

        final JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(graph), title,
                Dialog.ModalityType.APPLICATION_MODAL);
        _dialog = dialog;

        dialog.setLayout(new BorderLayout());

        // The same texts as in all other dialogs, they depend on the language of the system.
        JButton ok = new JButton(UIManager.getString("OptionPane.okButtonText"));
        JButton cancel = new JButton(UIManager.getString("OptionPane.cancelButtonText"));
        ok.addActionListener(e -> endEdit.run());
        cancel.addActionListener(e -> cancelEdit.run());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER));
        buttons.add(ok);
        buttons.add(cancel);

        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cancelEdit.run();
            }
        });

        dialog.add(editor, BorderLayout.CENTER);
        dialog.pack();
        dialog.setLocationRelativeTo(graph);
        // Waits until the dialog is closed.
        dialog.setVisible(true);
    }

    @Override
    public void closeEditor() {
        if (_dialog != null) {
            _dialog.dispose();
            _dialog = null;
        }
    }
}
