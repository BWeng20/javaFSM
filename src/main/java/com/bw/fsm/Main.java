package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.datamodel.null_datamodel.NullDatamodel;
import com.bw.fsm.serializer.FsmReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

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
            Path runConfigFolder = runConfigPath.getParent().toAbsolutePath();
            RunConfiguration config = load_run_config(runConfigPath);

            IncludePaths ic = new IncludePaths();
            for (String p : config.includes) {
                Path icp = Paths.get(p);
                if (!icp.isAbsolute()) {
                    icp = runConfigFolder.resolve(icp);
                }
                ic.add(icp);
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
                        executor, Collections.emptyList(), m.options.trace.mode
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


    public static @Nullable RunConfiguration load_run_config(@NotNull Path path) throws IOException {
        RunConfiguration config = null;
        String ext = IOTool.getFileExtension(path);
        switch (ext.toLowerCase(Locale.CANADA)) {
            case "yaml", "yml" -> config = RunConfiguration.fromYaml(path);
            case "json", "js" -> config = RunConfiguration.fromJson(path);
        }
        return config;
    }

}