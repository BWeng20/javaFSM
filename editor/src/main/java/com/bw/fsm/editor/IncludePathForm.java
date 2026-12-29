package com.bw.fsm.editor;

import org.jetbrains.annotations.NotNull;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Input field for the folders to search for included files.
 */
class IncludePathForm extends JPanel {

    private final JTextArea paths = new JTextArea(6, 50);

    IncludePathForm(@NotNull List<Path> includePaths) {
        super(new BorderLayout(5, 5));
        paths.setText(includePaths.stream().map(Path::toString).collect(Collectors.joining("\n")));
        JLabel label = new JLabel("Folders to search for included files, one per line");
        label.setLabelFor(paths);
        JButton add = new JButton("Add Folder...");
        add.addActionListener(e -> chooseFolder());
        JPanel south = new JPanel(new BorderLayout());
        south.add(add, BorderLayout.LINE_START);
        setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        add(label, BorderLayout.NORTH);
        add(new JScrollPane(paths), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            String text = paths.getText().stripTrailing();
            paths.setText((text.isEmpty() ? "" : text + "\n") + chooser.getSelectedFile().toPath());
        }
    }

    /**
     * Gets the folders in the order of the search.
     *
     * @throws IllegalArgumentException If one of them doesn't exist.
     */
    @NotNull List<Path> getPaths() {
        List<Path> folders = parse(paths.getText(), "\n");
        for (Path folder : folders) {
            if (!Files.isDirectory(folder)) {
                throw new IllegalArgumentException("The folder \"" + folder + "\" doesn't exist");
            }
        }
        return folders;
    }

    /**
     * Reads a list of paths.
     *
     * @throws java.nio.file.InvalidPathException If one of them is no path.
     */
    static @NotNull List<Path> parse(@NotNull String text, @NotNull String separator) {
        return Arrays.stream(text.split(Pattern.quote(separator))).map(String::strip).filter(path -> !path.isEmpty())
                .map(path -> Path.of(path).toAbsolutePath().normalize()).distinct().toList();
    }
}
