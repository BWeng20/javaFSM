package com.bw.fsm.editor;

import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.ScxmlFile;
import com.bw.fsm.editor.view.FsmGraphPanel;

import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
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
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/**
 * Window to edit one SCXML file.
 */
public class EditorFrame extends JFrame {

    private static final String TITLE = "FSM Editor";
    private static final String PREFS_LAST_FILE = "lastFile";
    private static final String PREFS_ANTIALIASING = "antialiasing";
    private static final String PREFS_FRACTIONAL_METRICS = "fractionalMetrics";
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
    private final FsmGraphPanel panel;
    private final JLabel status = new JLabel(" ");
    private final JMenuItem undo;
    private final JMenuItem redo;

    private transient ScxmlDocument document;
    /**
     * Null if the document was never stored.
     */
    private transient ScxmlFile file;

    public EditorFrame() {
        super(TITLE);
        panel = new FsmGraphPanel(new FsmGraphPanel.Listener() {
            @Override
            public void documentChanged() {
                status.setText(" ");
                updateState();
            }

            @Override
            public void message(String message) {
                status.setText(message);
            }
        });
        panel.setPreferredSize(new Dimension(900, 650));
        status.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
        add(panel, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        int ctrl = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenu fileMenu = new JMenu("File");
        fileMenu.setMnemonic('F');
        addItem(fileMenu, "New", KeyStroke.getKeyStroke(KeyEvent.VK_N, ctrl), this::createNew);
        addItem(fileMenu, "Open...", KeyStroke.getKeyStroke(KeyEvent.VK_O, ctrl), this::chooseFile);
        addItem(fileMenu, "Save", KeyStroke.getKeyStroke(KeyEvent.VK_S, ctrl), this::save);
        addItem(fileMenu, "Save as...", KeyStroke.getKeyStroke(KeyEvent.VK_S, ctrl | InputEvent.SHIFT_DOWN_MASK),
                this::saveAs);
        fileMenu.addSeparator();
        addItem(fileMenu, "Export SVG...", null, this::exportSvg);

        JMenu editMenu = new JMenu("Edit");
        editMenu.setMnemonic('E');
        undo = addItem(editMenu, "Undo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, ctrl), () -> restore(document::undo));
        redo = addItem(editMenu, "Redo", KeyStroke.getKeyStroke(KeyEvent.VK_Y, ctrl), () -> restore(document::redo));
        editMenu.addSeparator();
        addItem(editMenu, "New State...", null, panel::addState);
        addItem(editMenu, "Delete", null, panel::deleteSelected);
        editMenu.addSeparator();
        addItem(editMenu, "Arrange States", null, panel::arrangeStates);

        JMenu viewMenu = new JMenu("View");
        viewMenu.setMnemonic('V');
        var configuration = panel.getGraphConfiguration();
        addOption(viewMenu, "Antialiasing", PREFS_ANTIALIASING, true, value -> configuration._antialiasing = value);
        addOption(viewMenu, "Fractional Metrics", PREFS_FRACTIONAL_METRICS, false,
                value -> configuration._fractionalMetrics = value);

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

    private static JMenuItem addItem(JMenu menu, String text, KeyStroke key, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setAccelerator(key);
        item.addActionListener(e -> action.run());
        menu.add(item);
        return item;
    }

    private void addOption(JMenu menu, String text, String key, boolean defaultValue, Consumer<Boolean> setter) {
        JCheckBoxMenuItem item = new JCheckBoxMenuItem(text, preferences.getBoolean(key, defaultValue));
        setter.accept(item.isSelected());
        item.addItemListener(e -> {
            preferences.putBoolean(key, item.isSelected());
            setter.accept(item.isSelected());
            panel.repaint();
        });
        menu.add(item);
    }

    private void restore(Runnable action) {
        action.run();
        panel.refresh();
        updateState();
    }

    private void updateState() {
        undo.setEnabled(document.canUndo());
        redo.setEnabled(document.canRedo());
        String name = file == null ? "new" : file.getPath().getFileName().toString();
        setTitle((document.isModified() ? "*" : "") + name + " - " + TITLE);
    }

    private void showError(Exception e) {
        JOptionPane.showMessageDialog(this, e.getMessage() == null ? e.toString() : e.getMessage(), "Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private void setDocument(ScxmlDocument newDocument, ScxmlFile newFile) {
        document = newDocument;
        file = newFile;
        panel.setDocument(document);
        status.setText(" ");
        updateState();
    }

    private void setNewDocument() {
        try {
            setDocument(new ScxmlDocument(NEW_DOCUMENT), null);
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
        String last = preferences.get(PREFS_LAST_FILE, "");
        if (!last.isEmpty() && Files.isRegularFile(Path.of(last))) {
            open(Path.of(last));
        }
    }

    /**
     * Opens a file.
     */
    public void open(Path path) {
        try {
            ScxmlFile newFile = new ScxmlFile(path.toAbsolutePath());
            setDocument(new ScxmlDocument(newFile.getText()), newFile);
            preferences.put(PREFS_LAST_FILE, newFile.getPath().toString());
        } catch (IOException | DocumentException e) {
            showError(e);
        }
    }

    private JFileChooser createFileChooser(String description, String... extensions) {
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
    private Path chooseTarget(String description, String extension, String defaultName) {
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

    private boolean confirm(String question) {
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

    private boolean write(ScxmlFile target) {
        try {
            target.write(document.getText());
        } catch (IOException e) {
            showError(e);
            return false;
        }
        file = target;
        document.setSaved();
        preferences.put(PREFS_LAST_FILE, target.getPath().toString());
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
