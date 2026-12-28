package com.bw.fsm.ui;

import com.bw.fsm.ui.client.PackageFiles;
import com.bw.fsm.ui.sessions.FsmRun;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.io.Serial;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Shows the files of a package before they are uploaded and the errors if the package was rejected.
 */
class UploadDialog extends JDialog {

    @Serial
    private static final long serialVersionUID = 1L;

    enum Action {
        RESTART,
        START,
        NOTHING
    }

    interface UploadedListener {
        /**
         * @param run The run to restart, only set for this action.
         */
        void uploaded(@NotNull String packageName, @NotNull Action action, @Nullable FsmRun run);
    }

    private record Choice(@NotNull Action action, @Nullable FsmRun run) {
        @Override
        public String toString() {
            return switch (action) {
                case RESTART -> "Restart run " + run;
                case START -> "Start it with the entered name and data";
                case NOTHING -> "Only upload";
            };
        }
    }

    private final transient PackageFiles files;
    private final transient ServerPanel.Listener server;
    private final JTextField name;
    private final JComboBox<Choice> choices = new JComboBox<>();
    private final DefaultListModel<String> fileModel = new DefaultListModel<>();
    private final JTextArea messages = new JTextArea(6, 60);
    private final JButton addFiles = new JButton("Add Files...");
    private final JButton upload = new JButton("Upload");
    private transient UploadedListener uploadedListener;

    UploadDialog(@NotNull Window owner, @NotNull PackageFiles files, @NotNull String packageName,
                 @NotNull ServerPanel.Listener server) {
        super(owner, "Upload", ModalityType.APPLICATION_MODAL);
        this.files = files;
        this.server = server;
        name = new JTextField(packageName, 24);

        JLabel nameLabel = new JLabel("Package");
        nameLabel.setLabelFor(name);
        name.setToolTipText("An upload with the same name adds a new version");
        JLabel choiceLabel = new JLabel("Then");
        choiceLabel.setLabelFor(choices);
        addFiles.setToolTipText("Needed for files with a calculated path");
        JButton cancel = new JButton("Cancel");
        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 5));
        top.add(nameLabel);
        top.add(name);
        top.add(choiceLabel);
        top.add(choices);
        JList<String> fileList = new JList<>(fileModel);
        fileList.setVisibleRowCount(8);
        JSplitPane center = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(fileList),
                new JScrollPane(messages));
        center.setResizeWeight(0.5);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 5, 5));
        buttons.add(addFiles);
        buttons.add(upload);
        buttons.add(cancel);
        JPanel content = new JPanel(new BorderLayout(5, 5));
        content.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        content.add(BorderLayout.NORTH, top);
        content.add(BorderLayout.CENTER, center);
        content.add(BorderLayout.SOUTH, buttons);
        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        name.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateChoices();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateChoices();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                // Only for styles.
            }
        });
        addFiles.addActionListener(e -> addFiles());
        upload.addActionListener(e -> upload());
        cancel.addActionListener(e -> dispose());
        getRootPane().setDefaultButton(upload);
        showFiles();
        updateChoices();
        pack();
        setLocationRelativeTo(owner);
    }

    void setUploadedListener(@NotNull UploadedListener uploadedListener) {
        this.uploadedListener = uploadedListener;
    }

    private @NotNull String getPackageName() {
        return name.getText().trim();
    }

    private void updateChoices() {
        Choice selected = (Choice) choices.getSelectedItem();
        DefaultComboBoxModel<Choice> model = new DefaultComboBoxModel<>();
        server.getActiveRuns(getPackageName()).forEach(run -> model.addElement(new Choice(Action.RESTART, run)));
        model.addElement(new Choice(Action.START, null));
        model.addElement(new Choice(Action.NOTHING, null));
        if (selected != null && selected.action() == Action.NOTHING) {
            model.setSelectedItem(selected);
        }
        choices.setModel(model);
    }

    private void showFiles() {
        fileModel.clear();
        String main = files.getMainName();
        files.getContents().keySet().forEach(file -> fileModel.addElement(file.equals(main) ? file + "  (start)" : file));
        showMessages("", files.getNotes());
    }

    private void showMessages(@NotNull String title, @NotNull List<String> lines) {
        messages.setText(title + lines.stream().map(line -> line + "\n").collect(Collectors.joining()));
        messages.setCaretPosition(0);
    }

    private void addFiles() {
        JFileChooser chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setCurrentDirectory(files.getMainFolder().toFile());
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                for (File file : chooser.getSelectedFiles()) {
                    files.add(file.toPath());
                }
                showFiles();
            } catch (IOException e) {
                showFiles();
                showMessages(e.getMessage() + "\n", files.getNotes());
            }
        }
    }

    private void upload() {
        String packageName = getPackageName();
        if (packageName.isEmpty()) {
            showMessages("Enter a name for the package", List.of());
            return;
        }
        try {
            // Possibly the user has fixed the errors of the last upload.
            files.reload();
            showFiles();
        } catch (IOException e) {
            showMessages(e.getMessage(), List.of());
            return;
        }
        Choice choice = (Choice) choices.getSelectedItem();
        setBusy(true);
        showMessages("Uploading...", List.of());
        try {
            server.upload(packageName, files, errors -> {
                if (!isDisplayable()) {
                    // Closed by the user, so nothing is started.
                    return;
                }
                setBusy(false);
                if (errors.isEmpty()) {
                    dispose();
                    uploadedListener.uploaded(packageName, choice.action(), choice.run());
                } else {
                    showMessages("Not accepted by the server:\n", errors);
                }
            });
        } catch (IllegalArgumentException | IllegalStateException e) {
            setBusy(false);
            showMessages(e.getMessage(), List.of());
        }
    }

    private void setBusy(boolean busy) {
        for (JComponent component : new JComponent[]{name, choices, addFiles, upload}) {
            component.setEnabled(!busy);
        }
    }
}
