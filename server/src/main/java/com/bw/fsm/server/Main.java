package com.bw.fsm.server;

import com.bw.fsm.AccessLimits;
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
import com.bw.fsm.websocket.WebSocketEndpoint;
import com.bw.fsm.websocket.WebSocketOptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * CLI tool to execute FSMs that can be monitored and controlled by trace clients and can exchange events with FSMs of
 * other programs.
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
             [option...] [[<name>=]<scxml-file or rfsm-file> ...]

            Without a file, the server waits for clients that upload and start FSMs, and runs until it is stopped.
            In this case, -trace:port is needed. With files, it starts them immediately and ends if all runs have ended.
            With a name, e.g. bernd=light.scxml, the same file can be used several times.

            Options:
              -trace:port <n>         Port of the server on 127.0.0.1. 0 means any free port.
              -trace:token <text>     Clients have to log in with this token.
              -ws:port <n>            Port on 127.0.0.1 to receive events from FSMs of other programs, they can
                                      use the address ws://127.0.0.1:<n>/<name>. 0 means any free port.
              -ws:port <path>         Uses a domain socket for programs on the same computer instead, with the
                                      address ws+unix://<path>:/<name>.
              -ws:token <text>        Other programs need the same token to exchange events.
              -trace <mode>           What is printed: states, events or all. Default is states.
              -includePaths <paths>   Folders to search for files.
              -access:folders <paths> Folders uploaded FSMs can use. By default, they can only use files of their
                                      own package and of the include paths.
              -access:web <list>      Web addresses uploaded FSMs can load from, e.g. "https://example.com/scripts/",
                                      separated by commas. All addresses that start with it are allowed.
                                      By default, none are allowed.
              -access:events <list>   Programs on other computers uploaded FSMs can send events to, e.g.
                                      "ws://example.com:5600", separated by commas. By default, only programs on
                                      the same computer are allowed.
                                      All three options accept "all". Files specified here have no limits.
              -error:limit <n>        Maximal number of 'error.execution' events a session can raise
                                      without waiting for an event. Default 10, 0 for no limit.
              -datamodel:ecma:strict  Executes ECMAScript in strict mode.
              -help                   Prints this message and exits.
            """;

    private Main() {
    }

    public static void main(String @NotNull [] args) throws InterruptedException {
        final Arguments arguments;
        final @Nullable TraceServerOptions options;
        final WebSocketOptions event_options;
        final AccessLimits upload_limits;
        final FsmExecutor executor = new FsmExecutor(true);
        try {
            arguments = new Arguments(args, new Arguments.Option[]{PORT_OPTION, TOKEN_OPTION, HELP_OPTION,
                    WebSocketOptions.PORT_ARGUMENT, WebSocketOptions.TOKEN_ARGUMENT,
                    Arguments.TRACE_ARGUMENT_OPTION, Arguments.INCLUDE_PATH_ARGUMENT_OPTION,
                    AccessLimits.FOLDERS_ARGUMENT, AccessLimits.WEB_ARGUMENT, AccessLimits.EVENTS_ARGUMENT,
                    FsmExecutor.ERROR_LIMIT_ARGUMENT, new Arguments.Option("datamodel:ecma:strict")});
            if (arguments.options.containsKey(HELP_OPTION.name)) {
                System.out.println(USAGE);
                return;
            }
            final String port = arguments.options.get(PORT_OPTION.name);
            // Without a client, nobody could start an FSM.
            options = port == null && !arguments.final_args.isEmpty() ? null
                    : TraceServerOptions.local(parse_port(port), arguments.options.get(TOKEN_OPTION.name));
            event_options = WebSocketOptions.from_arguments(arguments.options);
            executor.set_global_options_from_arguments(arguments.options);
            upload_limits = AccessLimits.from_arguments(arguments.options);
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

        final FsmServer fsm_server = new FsmServer(executor, new ActionWrapper(), arguments.getTraceMode(),
                upload_limits);
        final TraceHistory history = new TraceHistory(HISTORY_SIZE);
        // Has to be set before the sessions are started, otherwise they are not traced.
        Tracer.set_tracer_factory(RecordTracer.create_factory(history));
        try (TraceServer ignored = options == null ? null : new TraceServer(history, options, fsm_server)) {
            WebSocketEndpoint.start(event_options, executor);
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
            // Other programs shall get the last events.
            executor.shutdown();
            // The clients shall get the last traces.
            if (options != null)
                Thread.sleep(200);
        } catch (IOException | IllegalArgumentException | RequestException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
        System.exit(0);
    }

    static int parse_port(@Nullable String port) {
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
