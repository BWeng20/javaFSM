package com.bw.fsm.editor;

import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.ScxmlChecker;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.ScxmlFile;
import com.bw.fsm.editor.view.FsmGraphPanel;
import com.bw.fsm.editor.view.ProblemList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;

/**
 * Window to edit one SCXML file.
 */
public class EditorFrame extends JFrame {

    private static final String TITLE = "FSM Editor";
    private static final String PREFS_LAST_FILE = "lastFile";
    private static final String PREFS_RECENT_FILES = "recentFiles";
    private static final String PREFS_INCLUDE_PATHS = "includePaths";
    private static final String PREFS_PROBLEMS = "problems";
    private static final String PREFS_ANTIALIASING = "antialiasing";
    private static final String PREFS_FRACTIONAL_METRICS = "fractionalMetrics";
    private static final String PREFS_STROKE_CONTROL_PURE = "strokeControlPure";
    private static final String NEW_DOCUMENT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scxml xmlns="http://www.w3.org/2005/07/scxml"
                   xmlns:md="http://berndwengenroth.de/GraphExtension/1.0"
                   version="1.0" initial="start">
                <state id="start">
                </state>
            </scxml>
            """;

    private final transient Preferences preferences = Preferences.userNodeForPackage(EditorFrame.class);
    // Older versions stored only one file.
    private final transient RecentFiles recentFiles = new RecentFiles(
            preferences.get(PREFS_RECENT_FILES, preferences.get(PREFS_LAST_FILE, "")));
    private final JMenu recentMenu = new JMenu("Open Recent");
    /**
     * The folders to search for included files.
     */
    private transient List<Path> includePaths;
    private final FsmGraphPanel panel;
    private final ProblemList problems;
    private final JLabel status = new JLabel(" ");
    private final JMenuItem undo;
    private final JMenuItem redo;

    private transient @UnknownNullability ScxmlDocument document;
    /**
     * Null if the document was never stored.
     */
    private transient @Nullable ScxmlFile file;

    public EditorFrame() {
        this(null);
    }

    /**
     * @param includePaths The folders to search for included files, null to use the stored ones.
     */
    public EditorFrame(@Nullable List<Path> includePaths) {
        super(TITLE);
        this.includePaths = includePaths != null ? includePaths : getStoredIncludePaths();
        AppIcon.set(this, "fsm-editor");
        panel = new FsmGraphPanel(new FsmGraphPanel.Listener() {
            @Override
            public void documentChanged() {
                status.setText(" ");
                updateState();
            }

            @Override
            public void message(@NotNull String message) {
                status.setText(message);
            }

            @Override
            public void openIncludedFile(@NotNull Path path, @Nullable String stateId) {
                if (openFile(path, EditorFrame.this::canDiscard) && stateId != null) {
                    panel.showState(stateId);
                }
            }
        });
        panel.setPreferredSize(new Dimension(900, 650));
        status.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
        add(panel, BorderLayout.CENTER);
        problems = new ProblemList(panel::show);
        JPanel south = new JPanel(new BorderLayout());
        south.add(problems, BorderLayout.CENTER);
        south.add(status, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        int ctrl = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenu fileMenu = new JMenu("File");
        fileMenu.setMnemonic('F');
        addItem(fileMenu, "New", KeyStroke.getKeyStroke(KeyEvent.VK_N, ctrl), this::createNew);
        addItem(fileMenu, "Open...", KeyStroke.getKeyStroke(KeyEvent.VK_O, ctrl), this::chooseFile);
        fileMenu.add(recentMenu);
        updateRecentMenu();
        addItem(fileMenu, "Save", KeyStroke.getKeyStroke(KeyEvent.VK_S, ctrl), this::save);
        addItem(fileMenu, "Save as...", KeyStroke.getKeyStroke(KeyEvent.VK_S, ctrl | InputEvent.SHIFT_DOWN_MASK),
                this::saveAs);
        fileMenu.addSeparator();
        addItem(fileMenu, "Include Paths...", null, this::editIncludePaths);
        addItem(fileMenu, "Export SVG...", null, this::exportSvg);

        JMenu editMenu = new JMenu("Edit");
        editMenu.setMnemonic('E');
        undo = addItem(editMenu, "Undo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, ctrl), () -> restore(document::undo));
        redo = addItem(editMenu, "Redo", KeyStroke.getKeyStroke(KeyEvent.VK_Y, ctrl), () -> restore(document::redo));
        editMenu.addSeparator();
        addItem(editMenu, "Copy", KeyStroke.getKeyStroke(KeyEvent.VK_C, ctrl), panel::copy);
        addItem(editMenu, "Paste", KeyStroke.getKeyStroke(KeyEvent.VK_V, ctrl), panel::paste);
        addItem(editMenu, "Select All", KeyStroke.getKeyStroke(KeyEvent.VK_A, ctrl), panel::selectAll);
        editMenu.addSeparator();
        addItem(editMenu, "New State...", null, panel::addState);
        addItem(editMenu, "Edit Content...", null, panel::editContent);
        addItem(editMenu, "Delete", KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), panel::deleteSelected);
        editMenu.addSeparator();
        addItem(editMenu, "Arrange States", null, panel::arrangeStates);

        JMenu viewMenu = new JMenu("View");
        viewMenu.setMnemonic('V');
        JMenuItem zoomIn = addItem(viewMenu, "Zoom In", KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, ctrl), () -> panel.zoom(1));
        JMenuItem zoomOut = addItem(viewMenu, "Zoom Out", KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, ctrl), () -> panel.zoom(-1));
        // The number pad has its own keys. On US keyboards, "+" is only reachable with Shift.
        addKeys(zoomIn, KeyStroke.getKeyStroke(KeyEvent.VK_ADD, ctrl), KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, ctrl));
        addKeys(zoomOut, KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, ctrl));
        addItem(viewMenu, "Original Size", KeyStroke.getKeyStroke(KeyEvent.VK_0, ctrl), panel::resetZoom);
        addItem(viewMenu, "Fit to Window", KeyStroke.getKeyStroke(KeyEvent.VK_9, ctrl), panel::fitToWindow);
        viewMenu.addSeparator();
        var configuration = panel.getGraphConfiguration();
        addOption(viewMenu, "Problems", PREFS_PROBLEMS, problems::setActive);
        addOption(viewMenu, "Antialiasing", PREFS_ANTIALIASING, configuration::setAntialiasing);
        addOption(viewMenu, "Fractional Metrics", PREFS_FRACTIONAL_METRICS, configuration::setFractionalMetrics);
        addOption(viewMenu, "Stroke Control Pure", PREFS_STROKE_CONTROL_PURE, configuration::setStrokeControlPure);

        JMenuBar menu = new JMenuBar();
        menu.add(fileMenu);
        menu.add(editMenu);
        menu.add(viewMenu);
        setJMenuBar(menu);

        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (canDiscard()) {
                    dispose();
                }
            }
        });
        setNewDocument();
    }

    private static @NotNull JMenuItem addItem(@NotNull JMenu menu, @NotNull String text, @Nullable KeyStroke key,
                                              @NotNull Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setAccelerator(key);
        item.addActionListener(e -> action.run());
        menu.add(item);
        return item;
    }

    /**
     * Adds more shortcuts for a menu item.
     */
    private void addKeys(@NotNull JMenuItem item, @NotNull KeyStroke... keys) {
        for (KeyStroke key : keys) {
            getRootPane().registerKeyboardAction(e -> item.doClick(0), key, JComponent.WHEN_IN_FOCUSED_WINDOW);
        }
    }

    /**
     * Adds an option that is on by default.
     */
    private void addOption(@NotNull JMenu menu, @NotNull String text, @NotNull String key,
                           @NotNull Consumer<Boolean> setter) {
        JCheckBoxMenuItem item = new JCheckBoxMenuItem(text, preferences.getBoolean(key, true));
        setter.accept(item.isSelected());
        item.addItemListener(e -> {
            preferences.putBoolean(key, item.isSelected());
            setter.accept(item.isSelected());
            panel.repaint();
        });
        menu.add(item);
    }

    private void restore(@NotNull Runnable action) {
        action.run();
        panel.refresh();
        updateState();
    }

    private void updateState() {
        undo.setEnabled(document.canUndo());
        redo.setEnabled(document.canRedo());
        problems.setProblems(ScxmlChecker.check(document));
        String name = file == null ? "new" : file.getPath().getFileName().toString();
        setTitle((document.isModified() ? "*" : "") + name + " - " + TITLE);
    }

    private void showError(@NotNull Exception e) {
        JOptionPane.showMessageDialog(this, e.getMessage() == null ? e.toString() : e.getMessage(), "Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private void setDocument(@NotNull ScxmlDocument newDocument, @Nullable ScxmlFile newFile) {
        document = newDocument;
        file = newFile;
        panel.setDocument(document);
        status.setText(" ");
        updateState();
    }

    private void setNewDocument() {
        try {
            ScxmlDocument newDocument = new ScxmlDocument(NEW_DOCUMENT);
            newDocument.setIncludePaths(includePaths);
            setDocument(newDocument, null);
        } catch (DocumentException e) {
            throw new IllegalStateException(e);
        }
    }

    private void createNew() {
        if (canDiscard()) {
            setNewDocument();
        }
    }

    /**
     * Opens the file of the last session, if it still exists.
     */
    void openLastFile() {
        if (!recentFiles.getFiles().isEmpty() && Files.isRegularFile(recentFiles.getFiles().getFirst())) {
            open(recentFiles.getFiles().getFirst());
        }
    }

    private void addRecentFile(@NotNull Path path) {
        recentFiles.add(path);
        updateRecentMenu();
    }

    private void updateRecentMenu() {
        preferences.put(PREFS_RECENT_FILES, recentFiles.toString());
        recentMenu.removeAll();
        for (Path path : recentFiles.getFiles()) {
            addItem(recentMenu, path.toString(), null, () -> openRecentFile(path));
        }
        recentMenu.setEnabled(!recentFiles.getFiles().isEmpty());
    }

    private void openRecentFile(@NotNull Path path) {
        if (!Files.isRegularFile(path)) {
            recentFiles.remove(path);
            updateRecentMenu();
            showError(new IOException(path + " doesn't exist anymore"));
        } else if (canDiscard()) {
            open(path);
        }
    }

    /**
     * Opens a file.
     */
    public void open(@NotNull Path path) {
        openFile(path, () -> true);
    }

    /**
     * @param canReplace Called if the file is correct, returns false to keep the current document.
     * @return True if the file was opened.
     */
    private boolean openFile(@NotNull Path path, @NotNull BooleanSupplier canReplace) {
        try {
            ScxmlFile newFile = new ScxmlFile(path.toAbsolutePath());
            ScxmlDocument newDocument = ScxmlDocument.open(newFile.getText(), newFile.getPath(), includePaths);
            if (!canReplace.getAsBoolean()) {
                return false;
            }
            setDocument(newDocument, newFile);
            addRecentFile(newFile.getPath());
            return true;
        } catch (IOException | DocumentException e) {
            showError(e);
            return false;
        }
    }

    private @NotNull List<Path> getStoredIncludePaths() {
        try {
            return IncludePathForm.parse(preferences.get(PREFS_INCLUDE_PATHS, ""), File.pathSeparator);
        } catch (InvalidPathException e) {
            // Written by something else
            return List.of();
        }
    }

    private void editIncludePaths() {
        IncludePathForm form = new IncludePathForm(includePaths);
        while (JOptionPane.showConfirmDialog(this, form, "Include Paths", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                setIncludePaths(form.getPaths());
                return;
            } catch (IllegalArgumentException e) {
                showError(e);
            }
        }
    }

    private void setIncludePaths(@NotNull List<Path> newPaths) {
        String text = newPaths.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        // The space for preferences is limited.
        if (text.length() > Preferences.MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("The paths are too long");
        }
        preferences.put(PREFS_INCLUDE_PATHS, text);
        includePaths = newPaths;
        document.setIncludePaths(includePaths);
        panel.refresh();
        updateState();
    }

    private @NotNull JFileChooser createFileChooser(@NotNull String description, @NotNull String... extensions) {
        JFileChooser chooser = new JFileChooser(file == null ? null : file.getPath().getParent().toFile());
        chooser.setFileFilter(new FileNameExtensionFilter(description, extensions));
        return chooser;
    }

    private void chooseFile() {
        if (canDiscard()) {
            JFileChooser chooser = createFileChooser("State Chart XML (SCXML) files", "scxml", "xml");
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                open(chooser.getSelectedFile().toPath());
            }
        }
    }

    /**
     * Asks for the target of a new file.
     *
     * @return null if cancelled.
     */
    private @Nullable Path chooseTarget(@NotNull String description, @NotNull String extension,
                                        @NotNull String defaultName) {
        JFileChooser chooser = createFileChooser(description, extension);
        chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), defaultName));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        Path target = chooser.getSelectedFile().toPath().toAbsolutePath();
        if (!target.getFileName().toString().contains(".")) {
            target = target.resolveSibling(target.getFileName() + "." + extension);
        }
        return !Files.exists(target) || confirm(target.getFileName() + " already exists. Overwrite it?") ? target : null;
    }

    private boolean confirm(@NotNull String question) {
        return JOptionPane.showConfirmDialog(this, question, TITLE, JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    /**
     * Asks what to do with unsaved changes.
     *
     * @return False if the user wants to continue with the current document.
     */
    private boolean canDiscard() {
        if (!document.isModified()) {
            return true;
        }
        int answer = JOptionPane.showConfirmDialog(this, "Save the changes?", TITLE, JOptionPane.YES_NO_CANCEL_OPTION);
        return answer == JOptionPane.NO_OPTION || answer == JOptionPane.YES_OPTION && save();
    }

    private boolean save() {
        if (file == null) {
            return saveAs();
        }
        try {
            if (file.isChangedOutside() && !confirm("The file was changed by another program. Overwrite it?")) {
                return false;
            }
        } catch (IOException e) {
            showError(e);
            return false;
        }
        return write(file);
    }

    private boolean saveAs() {
        Path target = chooseTarget("State Chart XML (SCXML) files", "scxml",
                file == null ? "new.scxml" : file.getPath().getFileName().toString());
        return target != null && write(file == null ? ScxmlFile.create(target) : file.withPath(target));
    }

    private boolean write(@NotNull ScxmlFile target) {
        try {
            target.write(document.getText());
        } catch (IOException e) {
            showError(e);
            return false;
        }
        boolean isOtherFile = file == null || !file.getPath().equals(target.getPath());
        file = target;
        document.setSaved();
        if (isOtherFile) {
            // The paths of included files start there.
            document.setFile(target.getPath());
            panel.refresh();
        }
        addRecentFile(target.getPath());
        updateState();
        return true;
    }

    private void exportSvg() {
        String name = panel.getLevel().getDisplayName();
        if (name.isEmpty()) {
            name = file == null ? "new" : file.getPath().getFileName().toString().replaceFirst("\\.[^.]*$", "");
        }
        Path target = chooseTarget("SVG images", "svg", name + ".svg");
        if (target != null) {
            try {
                Files.writeString(target, panel.toSvg(), StandardCharsets.UTF_8);
                status.setText("Stored " + target);
            } catch (IOException e) {
                showError(e);
            }
        }
    }
}
