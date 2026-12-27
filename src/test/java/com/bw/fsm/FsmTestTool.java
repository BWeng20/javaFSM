package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.SourceCode;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.datamodel.null_datamodel.NullDatamodel;
import com.bw.fsm.tracer.DefaultTracer;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.tracer.TraceMode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Methods to run FSMs in tests.
 */
public class FsmTestTool {

    public static final Map<String, String> STRICT = Map.of("datamodel:ecma:strict", "");

    private static List<String> datamodels;

    /**
     * True if this variant contains the ECMAScript datamodel and the current JVM can execute it.
     */
    public static synchronized boolean is_ecma_available() {
        return get_datamodels().contains(ECMAScriptDatamodel.ECMA_SCRIPT_LC);
    }

    /**
     * Returns the names of all datamodels that support expressions.
     */
    public static synchronized List<String> get_datamodels() {
        if (datamodels == null) {
            datamodels = new ArrayList<>();
            NullDatamodel.register();
            RFsmExpressionDatamodel.register();
            datamodels.add(RFsmExpressionDatamodel.RFSM_EXPRESSION_DATAMODEL_LC);
            if (StaticOptions.ecma) {
                try {
                    new ECMAScriptDatamodel(new GlobalData(new DefaultTracer())).clear();
                    ECMAScriptDatamodel.register();
                    datamodels.add(ECMAScriptDatamodel.ECMA_SCRIPT_LC);
                } catch (Throwable t) {
                    // The used version of GraalJS doesn't support all versions of Java.
                    System.err.println("ECMAScript is not tested, this JVM is not supported: " + t);
                }
            }
        }
        return datamodels;
    }

    public static Data source(String script) {
        return new Data.Source(new SourceCode(script, 0));
    }

    /**
     * Runs the FSM and returns the names of the final states or "timeout".
     *
     * @param events Events to send from outside.
     */
    public static String run(Fsm fsm, Map<String, String> options, int timeout, String... events) {
        get_datamodels();
        final FsmExecutor executor = new FsmExecutor(false);
        executor.set_global_options_from_arguments(options);
        final ScxmlSession session = fsm.start_fsm_with_data(new ActionWrapper(), executor, List.of(), TraceMode.NONE);
        for (String event : events)
            session.sender.enqueue(Event.new_simple(event));
        return finish(session, timeout);
    }

    /**
     * Waits for the end of the session. Returns the names of the final states or "timeout".
     */
    public static String finish(ScxmlSession session, int timeout) {
        try {
            session.thread.join(timeout);
            if (session.thread.isAlive()) {
                session.cancel();
                session.thread.join(1000);
                return "timeout";
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        return String.join(",", session.global_data.final_configuration);
    }

    public static void assert_final(String expected, String xml, Map<String, String> options, int timeout, String... events) {
        final Fsm fsm;
        try {
            fsm = new ScxmlReader().parse_from_xml(xml);
        } catch (IOException | RuntimeException e) {
            throw new AssertionError(e.getMessage() + ": " + xml, e);
        }
        assertEquals(expected, run(fsm, options, timeout, events), () -> options + " " + xml);
    }

    /**
     * The document has to reach state "pass".
     */
    public static void assert_passes(String xml) {
        assert_final("pass", xml, Map.of(), 5000);
    }
}
