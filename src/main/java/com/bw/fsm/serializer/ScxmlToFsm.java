package com.bw.fsm.serializer;

import com.bw.fsm.Arguments;
import com.bw.fsm.Fsm;
import com.bw.fsm.IncludePaths;
import com.bw.fsm.ScxmlReader;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * CLI tool to convert SCXML files to the binary format. Has the same arguments as "scxml_to_fsm" of rFSM.
 */
public class ScxmlToFsm {

    public static void usage(@NotNull PrintStream os) {
        os.println("""
                Converts an SCXML file to a binary file.
                
                Usage:
                 java com.bw.fsm.serializer.ScxmlToFsm <scxml-file> <rfsm-file> [option...]
                 Options:
                   -help                  Prints this message and exits.
                   -includePaths <paths>  Folders to search for included files, separated as in the
                                          system path.
                """);
    }

    public static void main(String @NotNull [] args) {
        System.exit(run(args));
    }

    /**
     * Executes the tool.
     *
     * @return The exit code: 0 if the file was written, 1 for wrong arguments, 2 if the conversion failed.
     */
    static int run(String @NotNull [] args) {
        final Arguments arguments;
        final IncludePaths include_paths;
        try {
            arguments = new Arguments(args, new Arguments.Option[]{
                    new Arguments.Option("help"),
                    Arguments.INCLUDE_PATH_ARGUMENT_OPTION});
            include_paths = new IncludePaths(arguments.getIncludePaths());
        } catch (IllegalArgumentException | InternalError e) {
            // InternalError is thrown by Log.panic
            System.err.println(e.getMessage());
            usage(System.err);
            return 1;
        }
        if (arguments.options.containsKey("help")) {
            usage(System.out);
            return 0;
        }
        if (arguments.final_args.size() != 2) {
            System.err.println("Expected an SCXML file and the binary file to write");
            usage(System.err);
            return 1;
        }

        final String source = arguments.final_args.get(0);
        final String target = arguments.final_args.get(1);
        try {
            convert(source, Path.of(target), include_paths);
            System.out.printf("'%s' written%n", target);
            return 0;
        } catch (IOException | InvalidPathException | InternalError e) {
            System.err.printf("Can't convert '%s' to '%s': %s%n", source, target, e);
            return 2;
        }
    }

    /**
     * Converts an SCXML file to a binary file. An FSM without name gets the name of the SCXML file, without folder
     * and extension.
     *
     * @param source Path or URL of the SCXML file.
     * @param target The binary file. An existing file is only replaced if the conversion was successful.
     */
    public static void convert(@NotNull String source, @NotNull Path target, @NotNull IncludePaths include_paths)
            throws IOException {
        final Fsm fsm = new ScxmlReader().withIncludePaths(include_paths).parse_from_url(source);
        final Path source_path = fsm.source_file == null ? null : fsm.source_file.get_path();
        if (source_path != null && Files.exists(target) && Files.isSameFile(source_path, target))
            throw new IOException("The SCXML file would be overwritten");
        // The reader uses the path as name. The binary file shall not contain the folders of the user.
        if (fsm.name == null || source_path != null && fsm.name.equals(source_path.toString()))
            fsm.name = get_fsm_name(source_path == null ? source : source_path.getFileName().toString());

        final ByteArrayOutputStream content = new ByteArrayOutputStream();
        new FsmWriter(new DefaultProtocolWriter(content)).write(fsm);
        Files.write(target, content.toByteArray());
    }

    /**
     * Get the name of the file without extension.
     *
     * @param file The name of a file or a URL.
     */
    static @NotNull String get_fsm_name(@NotNull String file) {
        final String name = file.replaceFirst("[?#].*", "").replaceFirst(".*/", "");
        final int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
