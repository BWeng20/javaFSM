package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.datamodel.null_datamodel.NullDatamodel;
import com.bw.fsm.serializer.FsmReader;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Locale;

/**
 * CLI tool to execute FMSs.
 */
public class Main {

    public static void usage(@NotNull PrintStream os) {
        os.println(
                """                    
                        FSM Main - loads and executes a FSM.
                        
                        Usage:
                         java com.bw.fsm.Main <run-configuration.json> [option...]
                         Options:
                           -help                 Prints this message and exists.
                           -error:limit <n>      Maximal number of 'error.execution' events a session can raise
                                                 without waiting for an event. Default 10, 0 for no limit.
                           -datamodel:ecma:strict
                                                 Executes ECMAScript in strict mode.
                        
                        """);

    }

    public static void main(String @NotNull [] args) throws IOException {

        Arguments arguments;
        try {
            arguments = new Arguments(args, new Arguments.Option[]{
                    new Arguments.Option("help"),
                    Arguments.TRACE_ARGUMENT_OPTION,
                    FsmExecutor.ERROR_LIMIT_ARGUMENT,
                    new Arguments.Option("datamodel:ecma:strict")});
        } catch (IllegalArgumentException ia) {
            System.err.println(ia.getMessage());
            usage(System.err);
            System.exit(1);
            // Will never been reached:
            return;
        }

        if (arguments.options.containsKey("help")) {
            usage(System.out);
            System.exit(0);
        }

        if (!arguments.final_args.isEmpty()) {

            if (StaticOptions.ecma) {
                ECMAScriptDatamodel.register();
            }
            NullDatamodel.register();
            RFsmExpressionDatamodel.register();

            String arg = arguments.final_args.getFirst();

            Path runConfigPath = Paths.get(arg);
            RunConfiguration config;
            try {
                config = load_run_config(runConfigPath);
            } catch (IllegalArgumentException ia) {
                System.err.println(ia.getMessage());
                System.exit(1);
                // Will never been reached:
                return;
            }
            Path runConfigFolder = get_folder(runConfigPath);

            IncludePaths ic = new IncludePaths();
            if (config.includes != null) {
                for (String p : config.includes) {
                    Path icp = Paths.get(p);
                    if (!icp.isAbsolute()) {
                        icp = runConfigFolder.resolve(icp);
                    }
                    ic.add(icp);
                }
            }

            FsmExecutor executor = new FsmExecutor(true);
            executor.set_include_paths(ic);
            executor.set_global_options_from_arguments(arguments.options);

            for (RunConfiguration.Machine m : config.machines) {
                Path p = Paths.get(m.path);
                if (!p.isAbsolute()) {
                    p = runConfigFolder.resolve(p);
                }
                Fsm fsm = load_fsm(p, ic);

                final ScxmlSession session = fsm.start_fsm_with_data(
                        new ActionWrapper(),
                        executor, Collections.emptyList(), m.get_trace_mode(arguments.getTraceMode())
                );

                if (m.timeoutMS > 0) {
                    final Timer watchdog = new Timer(m.timeoutMS, e -> {
                        if (session.thread.isAlive()) {
                            session.cancel();
                        }
                    });
                    watchdog.setRepeats(false);
                    watchdog.start();
                }
            }

            try {
                // The first argument is the run configuration.
                for (String fsm : arguments.final_args.subList(1, arguments.final_args.size())) {
                    executor.execute(fsm, new ActionWrapper(), arguments.getTraceMode());
                }
            } finally {
                executor.join();
            }
        } else {
            usage(System.out);
        }
    }


    public static @NotNull Fsm load_fsm(@NotNull Path file_path, @NotNull IncludePaths include_paths)
            throws IOException {
        String extension = IOTool.getFileExtension(file_path);
        ScxmlReader reader = new ScxmlReader().withIncludePaths(include_paths);
        switch (extension.toLowerCase(Locale.CANADA)) {
            case "rfsm" -> {
                return FsmReader.read_from_file(file_path);
            }
            case "scxml", "xml" -> {
                return reader.parse_from_xml_file(file_path);
            }
            default -> throw new IllegalArgumentException(String.format("No reader to load '%s'", file_path));
        }
    }


    /**
     * Loads a run configuration.
     *
     * @throws IllegalArgumentException If the type of the file is not supported or if required entries are missing.
     */
    public static @NotNull RunConfiguration load_run_config(@NotNull Path path) throws IOException {
        String ext = IOTool.getFileExtension(path);
        RunConfiguration config = switch (ext.toLowerCase(Locale.CANADA)) {
            case "yaml", "yml" -> RunConfiguration.fromYaml(path);
            case "json", "js" -> RunConfiguration.fromJson(path);
            default -> throw new IllegalArgumentException(String.format(
                    "No reader to load the run configuration '%s', expected json, js, yaml or yml", path));
        };
        if (config.machines == null)
            throw new IllegalArgumentException(String.format("'machines' is missing in '%s'", path));
        for (RunConfiguration.Machine m : config.machines) {
            if (m.path == null)
                throw new IllegalArgumentException(String.format("A machine without 'path' in '%s'", path));
        }
        return config;
    }

    /**
     * The absolute folder of a file, also if the path contains only the name of the file.
     */
    static @NotNull Path get_folder(@NotNull Path file) {
        return file.toAbsolutePath().getParent();
    }

}