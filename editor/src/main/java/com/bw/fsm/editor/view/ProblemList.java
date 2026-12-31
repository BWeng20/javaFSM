package com.bw.fsm.editor.view;

import com.bw.fsm.editor.document.Problem;

import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/**
 * Shows the problems of a document. It is only visible if there are any.
 */
public class ProblemList extends JPanel {

    private final JLabel title = new JLabel();
    private final JList<Problem> list = new JList<>();
    private boolean isActive = true;

    /**
     * @param listener Called if the user selects a problem.
     */
    public ProblemList(@NotNull Consumer<Problem> listener) {
        super(new BorderLayout());
        title.setLabelFor(list);
        title.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(4);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> parent, Object value, int index, boolean isSelected,
                                                          boolean hasFocus) {
                String text = value instanceof Problem problem ? (problem.isError() ? "Error: " : "Warning: ") + problem
                        : String.valueOf(value);
                return super.getListCellRendererComponent(parent, text, index, isSelected, hasFocus);
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && list.getSelectedValue() != null) {
                listener.accept(list.getSelectedValue());
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                // Also if it was already selected
                if (list.getSelectedValue() != null) {
                    listener.accept(list.getSelectedValue());
                }
            }
        });
        add(title, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.CENTER);
        setProblems(List.of());
    }

    /**
     * Shows other problems.
     */
    public void setProblems(@NotNull List<Problem> problems) {
        long errors = problems.stream().filter(Problem::isError).count();
        title.setText("Problems (" + problems.size() + ")"
                + (errors == 0 ? "" : ", " + errors + (errors == 1 ? " prevents" : " prevent") + " the start"));
        list.setListData(problems.toArray(Problem[]::new));
        updateVisibility();
    }

    /**
     * Shows or hides the problems.
     */
    public void setActive(boolean active) {
        isActive = active;
        updateVisibility();
    }

    private void updateVisibility() {
        setVisible(isActive && list.getModel().getSize() > 0);
    }

    @NotNull JList<Problem> getList() {
        return list;
    }
}
