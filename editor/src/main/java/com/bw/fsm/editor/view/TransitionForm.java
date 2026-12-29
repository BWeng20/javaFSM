package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.TransitionData;

import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.TreeSet;

/**
 * Input fields for the properties of a transition.
 */
class TransitionForm extends JPanel {

    private static final String EXTERNAL = "external";
    private static final String INTERNAL = "internal";

    private final transient TransitionData original;
    private final JComboBox<String> type = new JComboBox<>(new String[]{EXTERNAL, INTERNAL});
    private final JTextField events = new JTextField(30);
    private final JTextArea condition = new JTextArea(4, 30);
    private final JList<String> targets;
    private final JTextArea content;

    /**
     * Creates a new form.
     *
     * @param data     The initial values.
     * @param xml      The initial executable content.
     * @param stateIds All possible targets.
     */
    TransitionForm(@NotNull TransitionData data, @NotNull String xml, @NotNull Collection<String> stateIds) {
        super(new GridBagLayout());
        original = data;

        TreeSet<String> ids = new TreeSet<>(stateIds);
        ids.addAll(data.targets());
        targets = new JList<>(ids.toArray(String[]::new));
        targets.setVisibleRowCount(6);
        targets.setSelectedIndices(data.targets().stream().mapToInt(id -> ids.headSet(id).size()).toArray());

        type.setSelectedItem(data.internal() ? INTERNAL : EXTERNAL);
        events.setText(String.join(" ", data.events()));
        events.setToolTipText("Separated by spaces");
        condition.setText(data.condition());
        content = ContentForm.createXmlField(8, 60, xml);
        content.setToolTipText("XML elements, e.g. <log>, <assign> or <send>");

        setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        addRow(0, "Type", type, type, 0);
        addRow(1, "Events", events, events, 0);
        addRow(2, "Condition", condition, new JScrollPane(condition), 1);
        addRow(3, "Targets", targets, new JScrollPane(targets), 1);
        addRow(4, "Actions", content, new JScrollPane(content), 2);
    }

    private void addRow(int row, @NotNull String text, @NotNull JComponent field, @NotNull JComponent component,
                        double weightY) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = row;
        gc.anchor = GridBagConstraints.NORTHWEST;
        gc.insets = new Insets(2, 0, 2, 5);
        add(label, gc);
        gc.gridx = 1;
        gc.weightx = 1;
        gc.weighty = weightY;
        gc.fill = GridBagConstraints.BOTH;
        add(component, gc);
    }

    /**
     * Shows the selected target, it is possibly outside the visible part of the list.
     */
    @Override
    public void addNotify() {
        super.addNotify();
        // The list has no size before the dialog is shown.
        SwingUtilities.invokeLater(() -> targets.ensureIndexIsVisible(targets.getSelectedIndex()));
    }

    /**
     * Gets the XML text of the executable content.
     */
    @NotNull String getContent() {
        return content.getText();
    }

    @NotNull TransitionData getData() {
        String eventText = events.getText().trim();
        List<String> selected = targets.getSelectedValuesList();
        // The list is sorted, but the order in the file is only changed if it is necessary.
        boolean isSame = new HashSet<>(selected).equals(new HashSet<>(original.targets()));
        return new TransitionData(INTERNAL.equals(type.getSelectedItem()),
                eventText.isEmpty() ? List.of() : List.of(eventText.split("\\s+")),
                condition.getText().isBlank() ? null : condition.getText().trim(),
                isSame ? original.targets() : selected);
    }
}
