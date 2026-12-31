package com.bw.fsm.ui;

import com.bw.fsm.ui.client.PackageFiles;
import com.bw.fsm.ui.client.PackageInfo;
import com.bw.fsm.ui.sessions.FsmRun;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.io.Serial;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Uploads FSMs, starts, stops and restarts them.
 */
class ServerPanel extends JPanel {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Executes the commands of the user. Exceptions are shown as error.
     */
    interface Listener {
        /**
         * @param resultListener Gets all errors, the list is empty if the package was accepted.
         */
        void upload(@NotNull String packageName, @NotNull PackageFiles files,
                    @NotNull Consumer<List<String>> resultListener);

        /**
         * @param name Name of the run, can be empty.
         * @param data JSON object, can be empty.
         */
        void startPackage(@NotNull String name, @NotNull String packageName, @NotNull String data);

        void stopRun(@NotNull FsmRun run);

        void restartRun(@NotNull FsmRun run);

        /**
         * Gets the active runs of a package, the newest one first.
         */
        @NotNull List<FsmRun> getActiveRuns(@NotNull String packageName);

        /**
         * Requests the packages, as other clients can add some.
         */
        void updatePackages();

        /**
         * @param message The error or a blank text if there is none.
         */
        void showError(@NotNull String message);
    }

    private final transient Listener listener;
    private final JComboBox<PackageInfo> packages = new JComboBox<>();
    private final JTextField runName = new JTextField(8);
    private final JTextField data = new JTextField(14);
    private final JButton start = new JButton("Start");
    private final JLabel runLabel = new JLabel();
    private final JButton restart = new JButton("Restart Run");
    private final JButton stop = new JButton("Stop Run");
    private final transient Map<File, String> uploadedNames = new HashMap<>();
    private transient List<PackageInfo> shownPackages = List.of();
    private transient @Nullable FsmRun run;
    private @Nullable File lastFile;

    ServerPanel(@NotNull Listener listener) {
        super(new GridBagLayout());
        this.listener = listener;

        JButton upload = new JButton("Upload...");
        upload.setToolTipText("Uploads an SCXML file with all files it needs");
        packages.setPrototypeDisplayValue(new PackageInfo("some long package name", 10));
        packages.setToolTipText("The FSMs that can be started, with their newest version");
        runName.setToolTipText("Name of the run in addresses, e.g. to start the same FSM several times. Can be empty");
        data.setToolTipText("Initial values for the data of the FSM as JSON, e.g. {\"x\": 1}. Can be empty");
        restart.setToolTipText("Replaces this run by the newest version, with the same name and start data");
        stop.setToolTipText("Ends this run with all its sessions. A program that was started with files ends together with its last run");
        JLabel packageLabel = new JLabel("Package");
        packageLabel.setLabelFor(packages);
        JLabel nameLabel = new JLabel("Name");
        nameLabel.setLabelFor(runName);
        JLabel dataLabel = new JLabel("Start data (JSON)");
        dataLabel.setLabelFor(data);

        FormGrid.setShrinkable(packages, runName, data);
        // Long names shall not change the size of the panel.
        runLabel.setMinimumSize(new Dimension(0, 0));

        add(upload, FormGrid.cell(0, 0, 1, 0));
        add(packageLabel, FormGrid.cell(1, 0, 1, 0));
        add(packages, FormGrid.cell(2, 0, 1, 1));
        add(nameLabel, FormGrid.cell(3, 0, 1, 0));
        add(runName, FormGrid.cell(4, 0, 1, 0.4));
        add(dataLabel, FormGrid.cell(5, 0, 1, 0));
        add(data, FormGrid.cell(6, 0, 1, 1));
        add(start, FormGrid.cell(7, 0, 1, 0));

        JPanel runControls = new JPanel(new BorderLayout(5, 0));
        runControls.add(BorderLayout.LINE_START, stop);
        runControls.add(BorderLayout.CENTER, runLabel);
        add(restart, FormGrid.cell(0, 1, 1, 0));
        add(runControls, FormGrid.cell(1, 1, GridBagConstraints.REMAINDER, 1));
        setBorder(BorderFactory.createEmptyBorder(0, 0, 5, 0));

        packages.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                listener.updatePackages();
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                // Nothing to do.
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
                // Nothing to do.
            }
        });
        upload.addActionListener(e -> chooseFile());
        start.addActionListener(e -> startPackage());
        runName.addActionListener(e -> startPackage());
        data.addActionListener(e -> startPackage());
        restart.addActionListener(e -> execute(() -> listener.restartRun(run)));
        stop.addActionListener(e -> execute(() -> listener.stopRun(run)));
        setPackages(List.of());
        setRun(null, false);
    }

    /**
     * Shows the packages of the server. The selection is kept if possible.
     */
    void setPackages(@NotNull List<PackageInfo> newPackages) {
        if (!newPackages.equals(shownPackages)) {
            PackageInfo selected = (PackageInfo) packages.getSelectedItem();
            boolean isOpen = packages.isPopupVisible();
            packages.setPopupVisible(false);
            shownPackages = List.copyOf(newPackages);
            packages.setModel(new DefaultComboBoxModel<>(newPackages.toArray(new PackageInfo[0])));
            if (selected != null) {
                selectPackage(selected.name());
            }
            packages.setPopupVisible(isOpen);
        }
        packages.setEnabled(!shownPackages.isEmpty());
        start.setEnabled(!shownPackages.isEmpty());
    }

    private void selectPackage(@NotNull String name) {
        shownPackages.stream().filter(info -> info.name().equals(name)).findFirst()
                .ifPresent(packages::setSelectedItem);
    }

    /**
     * Sets the run of the selected session.
     *
     * @param newRun Null if there is none.
     */
    void setRun(@Nullable FsmRun newRun, boolean isActive) {
        run = newRun;
        runLabel.setText(run == null ? "No run selected" : "Run " + run);
        restart.setEnabled(run != null && (isActive || run.isKnown()));
        stop.setEnabled(run != null && isActive);
    }

    /**
     * Has to be called if the connection is closed.
     */
    void disconnected() {
        setPackages(List.of());
        setRun(null, false);
    }

    private void startPackage() {
        if (packages.getSelectedItem() instanceof PackageInfo info) {
            execute(() -> listener.startPackage(runName.getText(), info.name(), data.getText()));
        }
    }

    private void execute(@NotNull Runnable command) {
        listener.showError(" ");
        try {
            command.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            listener.showError(e.getMessage());
        }
    }

    /**
     * Gets the default name of the package for a file.
     */
    static @NotNull String getPackageName(@NotNull Path file) {
        return file.getFileName().toString().replaceFirst("(?i)\\.(scxml|xml)$", "");
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select the FSM to upload");
        chooser.setFileFilter(new FileNameExtensionFilter("SCXML files", "scxml", "xml"));
        if (lastFile != null) {
            chooser.setSelectedFile(lastFile);
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            openUpload(chooser.getSelectedFile());
        }
    }

    /**
     * Shows the files that are needed by an FSM and uploads them if the user agrees.
     */
    void openUpload(@NotNull File file) {
        lastFile = file;
        listener.showError(" ");
        PackageFiles files;
        try {
            files = new PackageFiles(file.toPath());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Upload", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String name = uploadedNames.getOrDefault(file, getPackageName(file.toPath()));
        UploadDialog uploadDialog = new UploadDialog(SwingUtilities.getWindowAncestor(this), files, name, listener);
        uploadDialog.setUploadedListener((uploadedName, action, replacedRun) -> {
            uploadedNames.put(file, uploadedName);
            selectPackage(uploadedName);
            execute(() -> {
                switch (action) {
                    case RESTART -> listener.restartRun(replacedRun);
                    case START -> listener.startPackage(runName.getText(), uploadedName, data.getText());
                    case NOTHING -> {
                        // Can be started later.
                    }
                }
            });
        });
        uploadDialog.setVisible(true);
    }
}
