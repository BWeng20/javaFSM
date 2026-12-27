package com.bw.fsm.server;

import com.bw.fsm.Arguments;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.FsmServer;
import com.bw.fsm.IncludePaths;
import com.bw.fsm.RequestException;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.datamodel.null_datamodel.NullDatamodel;
import com.bw.fsm.tracer.Tracer;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * CLI tool to execute FSMs that can be monitored and controlled by trace clients.
 */
public final class Main {

    /**
     * Number of traces that are kept for clients that connect later.
     */
    private static final int HISTORY_SIZE = 10_000;

    static final Arguments.Option PORT_OPTION = new Arguments.Option("trace:port").withValue();
    static final Arguments.Option TOKEN_OPTION = new Arguments.Option("trace:token").withValue();
    private static final Arguments.Option HELP_OPTION = new Arguments.Option("help");

    private static final String USAGE = """
            FSM Trace Server - executes FSMs that can be monitored and controlled by trace clients.

            Usage:
             -trace:port <n> [option...] [[<name>=]<scxml-file or rfsm-file> ...]

            Without a file, the server waits for clients that upload and start FSMs, and runs until it is stopped.
            With files, it starts them immediately and ends if all runs have ended.
            With a name, e.g. bernd=light.scxml, the same file can be used several times.

            Options:
              -trace:port <n>         Port of the server on 127.0.0.1. 0 means any free port.
              -trace:token <text>     Clients have to log in with this token.
              -trace <mode>           What is printed: methods, states, events, arguments, results or all.
              -includePaths <paths>   Folders to search for files.
              -error:limit <n>        Maximal number of 'error.execution' events a session can raise
                                      without waiting for an event. Default 10, 0 for no limit.
              -datamodel:ecma:strict  Executes ECMAScript in strict mode.
              -help                   Prints this message and exits.
            """;

    private Main() {
    }

    public static void main(String[] args) throws InterruptedException {
        final Arguments arguments;
        final TraceServerOptions options;
        final FsmExecutor executor = new FsmExecutor(true);
        try {
            arguments = new Arguments(args, new Arguments.Option[]{PORT_OPTION, TOKEN_OPTION, HELP_OPTION,
                    Arguments.TRACE_ARGUMENT_OPTION, Arguments.INCLUDE_PATH_ARGUMENT_OPTION,
                    FsmExecutor.ERROR_LIMIT_ARGUMENT, new Arguments.Option("datamodel:ecma:strict")});
            if (arguments.options.containsKey(HELP_OPTION.name)) {
                System.out.println(USAGE);
                return;
            }
            options = TraceServerOptions.local(parse_port(arguments.options.get(PORT_OPTION.name)),
                    arguments.options.get(TOKEN_OPTION.name));
            executor.set_global_options_from_arguments(arguments.options);
        } catch (IllegalArgumentException | InternalError e) {
            // Missing values are reported by an InternalError.
            System.err.println(e.getMessage());
            System.err.println(USAGE);
            System.exit(1);
            return;
        }
        executor.set_include_paths(new IncludePaths(arguments.getIncludePaths()));

        ECMAScriptDatamodel.register();
        NullDatamodel.register();
        RFsmExpressionDatamodel.register();

        final FsmServer fsm_server = new FsmServer(executor, new ActionWrapper(), arguments.getTraceMode());
        final TraceHistory history = new TraceHistory(HISTORY_SIZE);
        // Has to be set before the sessions are started, otherwise they are not traced.
        Tracer.set_tracer_factory(RecordTracer.create_factory(history));
        try (TraceServer ignored = new TraceServer(history, options, fsm_server)) {
            if (arguments.final_args.isEmpty()) {
                System.out.println("Waiting for clients that upload and start FSMs.");
                new CountDownLatch(1).await();
            }
            for (String argument : arguments.final_args) {
                final var file = FsmServer.split_name(argument);
                fsm_server.add_document(file.getValue());
                fsm_server.start(file.getKey(), file.getValue(), null, List.of());
            }
            fsm_server.wait_for_all();
            System.out.println("All FSMs have ended.");
            // The clients shall get the last traces.
            Thread.sleep(200);
        } catch (IOException | IllegalArgumentException | RequestException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
        executor.shutdown();
        System.exit(0);
    }

    static int parse_port(String port) {
        if (port == null)
            throw new IllegalArgumentException(String.format("Option '-%s' is missing", PORT_OPTION.name));
        try {
            final int number = Integer.parseInt(port.trim());
            if (number >= 0 && number <= 65535)
                return number;
        } catch (NumberFormatException e) {
            // Reported below
        }
        throw new IllegalArgumentException(String.format(
                "Illegal value '%s' for option '%s', a port number is expected", port, PORT_OPTION.name));
    }
}
