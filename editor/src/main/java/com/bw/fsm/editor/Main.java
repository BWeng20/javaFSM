package com.bw.fsm.editor;

import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.ScxmlFile;
import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.editor.view.SvgExport;
import com.formdev.flatlaf.FlatDarkLaf;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Starts the editor or creates an SVG image without UI.
 */
public final class Main {

    private static final String USAGE = """
            Arguments:
              [<scxml-file>]                                   Opens the editor.
              -export <svg-file> <scxml-file> [<state-id>]     Creates an image, optionally of the inner states of a state.
              -help                                            Prints this text.""";

    private Main() {
    }

    public static void main(String @NotNull [] args) {
        if (args.length > 0 && args[0].startsWith("-")) {
            if (args[0].equals("-export") && (args.length == 3 || args.length == 4)) {
                try {
                    export(Path.of(args[1]), Path.of(args[2]), args.length == 4 ? args[3] : null);
                } catch (IOException | DocumentException | IllegalArgumentException e) {
                    System.err.println(e.getMessage() == null ? e : e.getMessage());
                    System.exit(1);
                }
            } else {
                System.out.println(USAGE);
                if (!args[0].equals("-help")) {
                    System.exit(1);
                }
            }
            return;
        }
        SwingUtilities.invokeLater(() -> {
            FlatDarkLaf.setup();
            EditorFrame frame = new EditorFrame();
            frame.pack();
            frame.setLocationByPlatform(true);
            frame.setVisible(true);
            if (args.length > 0) {
                frame.open(Path.of(args[0]));
            } else {
                frame.openLastFile();
            }
        });
    }

    static void export(@NotNull Path svgFile, @NotNull Path scxmlFile, @Nullable String stateId)
            throws IOException, DocumentException {
        ScxmlDocument document = new ScxmlDocument(new ScxmlFile(scxmlFile).getText(), scxmlFile);
        StateNode level = stateId == null ? document.getRoot() : document.getState(stateId);
        if (level == null) {
            throw new IllegalArgumentException("Unknown state: " + stateId);
        }
        Files.writeString(svgFile, SvgExport.toSvg(document, level), StandardCharsets.UTF_8);
    }
}
