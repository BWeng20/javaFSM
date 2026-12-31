package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.StateNode;

import org.jetbrains.annotations.NotNull;

import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Shows the path to the shown state. A click selects one of its parents.
 */
final class Breadcrumbs extends JPanel {

    private final transient Consumer<StateNode> listener;

    Breadcrumbs(@NotNull Consumer<StateNode> listener) {
        super(new FlowLayout(FlowLayout.LEADING, 2, 2));
        this.listener = listener;
    }

    void setLevel(@NotNull StateNode level) {
        removeAll();
        List<StateNode> nodes = new ArrayList<>();
        for (StateNode node = level; node != null; node = node.getParent()) {
            nodes.addFirst(node);
        }
        for (StateNode node : nodes) {
            if (node.getParent() != null) {
                add(new JLabel(">"));
            }
            String name = node.getDisplayName();
            JButton button = new JButton(name.isEmpty()
                    ? "(" + (node.isFragment() ? "fragment" : node.getKind().name().toLowerCase(Locale.ROOT)) + ")" : name);
            button.setEnabled(node != level);
            button.addActionListener(e -> listener.accept(node));
            add(button);
        }
        revalidate();
        repaint();
    }
}
