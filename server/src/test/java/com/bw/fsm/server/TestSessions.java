package com.bw.fsm.server;

import com.bw.fsm.Data;
import com.bw.fsm.FsmExecutor;
import com.bw.fsm.FsmServer;
import com.bw.fsm.ScxmlSession;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.tracer.TraceMode;
import com.bw.fsm.tracer.Tracer;

import java.io.IOException;
import java.util.List;

/**
 * The tracer factory is global, so all tests use the same history.
 */
final class TestSessions {

    static final TraceHistory HISTORY = new TraceHistory(10_000);
    /**
     * Shared by all tests, so each test needs its own package names.
     */
    static final FsmServer FSM_SERVER;

    static {
        ECMAScriptDatamodel.register();
        RFsmExpressionDatamodel.register();
        Tracer.set_tracer_factory(RecordTracer.create_factory(HISTORY));
        FSM_SERVER = new FsmServer(new FsmExecutor(false), new ActionWrapper(), TraceMode.NONE);
    }

    private TestSessions() {
    }

    static String scxml(String datamodel, String content) {
        return "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' name='test' datamodel='"
                + datamodel + "'>" + content + "</scxml>";
    }

    /**
     * Action "wait" needs 1 ms, "abort" ends the session with an error.
     */
    static ScxmlSession start(String datamodel, String content) throws IOException {
        final ActionWrapper actions = new ActionWrapper();
        actions.add_action("wait", (arguments, global) -> {
            Thread.sleep(1);
            return Data.Null.NULL;
        });
        actions.add_action("abort", (arguments, global) -> {
            throw new InternalError("Expected by the test");
        });
        return new FsmExecutor(false).execute_with_data_from_xml(
                scxml(datamodel, content), actions, List.of(), null, "", TraceMode.NONE);
    }

    static ScxmlSession start(String content) throws IOException {
        return start("rfsm-expression", content);
    }
}
