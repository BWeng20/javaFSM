package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.StateNode;

import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Font;

/**
 * Text field for the content of a state that is not shown by the diagram.
 */
class ContentForm extends JPanel {

    private final JTextArea content;

    ContentForm(@NotNull StateNode state, @NotNull String text) {
        super(new BorderLayout(5, 5));
        content = createXmlField(20, 80, text);
        JLabel label = new JLabel("XML elements: " + String.join(", ", ScxmlDocument.getContentElements(state)));
        label.setLabelFor(content);
        setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        add(label, BorderLayout.NORTH);
        add(new JScrollPane(content), BorderLayout.CENTER);
    }

    /**
     * Gets the title for the dialog.
     */
    static @NotNull String getTitle(@NotNull StateNode state) {
        String name = state.getDisplayName();
        return "Content of " + (name.isEmpty() ? "State Machine" : '"' + name + '"');
    }

    static @NotNull JTextArea createXmlField(int rows, int columns, @NotNull String text) {
        JTextArea field = new JTextArea(text, rows, columns);
        field.setFont(new Font(Font.MONOSPACED, Font.PLAIN, field.getFont().getSize()));
        field.setTabSize(4);
        field.setCaretPosition(0);
        return field;
    }

    @NotNull String getContent() {
        return content.getText();
    }

    void setContent(@NotNull String text) {
        content.setText(text);
    }
}
