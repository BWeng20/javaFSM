package com.bw.fsm.websocket;

import com.bw.fsm.FsmExecutor;
import com.bw.fsm.ScxmlSession;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.ecma.ECMAScriptDatamodel;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.tracer.TraceMode;

import java.io.IOException;
import java.util.List;

import static org.testng.Assert.*;

/**
 * A "program" with its own executor.
 */
final class TestProgram implements AutoCloseable {

    /**
     * Answers each "ping" with the received data.
     */
    static final String ECHO = """
            <state id='s'>
              <transition event='ping'><send event='pong' targetexpr='_event.origin'>
                <param name='d' expr='_event.data'/></send></transition>
              <transition event='stop' target='pass'/></state>""";

    static {
        ECMAScriptDatamodel.register();
        RFsmExpressionDatamodel.register();
    }

    final FsmExecutor executor = new FsmExecutor(false);
    final WebSocketEndpoint endpoint;

    TestProgram(WebSocketOptions options) throws IOException {
        endpoint = WebSocketEndpoint.start(options, executor);
    }

    /**
     * Accepts connections.
     */
    static TestProgram server() throws IOException {
        return new TestProgram(WebSocketOptions.local(0, null));
    }

    /**
     * Can only open connections.
     */
    static TestProgram client() throws IOException {
        return new TestProgram(WebSocketOptions.without_port(null));
    }

    @Override
    public void close() {
        executor.shutdown();
    }

    String address(String name) {
        return "ws://127.0.0.1:" + endpoint.get_address().getPort() + "/" + name;
    }

    ScxmlSession start(String name, String content) throws IOException {
        return start(name, "rfsm-expression", content);
    }

    ScxmlSession start(String name, String datamodel, String content) throws IOException {
        final String xml = String.format("<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' name='test' "
                + "datamodel='%s'>%s<final id='pass'/><final id='fail'/></scxml>", datamodel, content);
        final ScxmlSession session = executor.execute_with_data_from_xml(
                xml, new ActionWrapper(), List.of(), null, "", TraceMode.NONE);
        executor.set_session_name(session.session_id, name);
        return session;
    }

    /**
     * Waits for the end of the session and checks the final state.
     */
    static void assert_passes(ScxmlSession session) {
        assert_passes(session, "");
    }

    static void assert_passes(ScxmlSession session, String message) {
        try {
            session.thread.join(30_000);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        assertFalse(session.thread.isAlive(), "No end " + message);
        assertEquals(session.global_data.final_configuration, List.of("pass"), message);
    }

    /**
     * Sends "ping" to an address and waits for the answer.
     */
    static String ping(String address) {
        return """
                <datamodel><data id='o' expr="{'peer':'@','list':[1,2.5,'1+1',true,null]}"/></datamodel>
                <state id='s'>
                  <onentry><send event='ping' id='p1' targetexpr='o.peer'><param name='o' expr='o'/></send></onentry>
                  <transition event='pong' cond="_event.data.d.o.list[2]=='1+1' &amp;&amp;
                    _event.data.d.o.list[1]==2.5 &amp;&amp;
                    _event.origintype=='http://www.w3.org/TR/scxml/#SCXMLEventProcessor'" target='pass'/>
                  <transition event='*' target='fail'/></state>""".replace("@", address);
    }

    /**
     * Sends an event and expects that it can't be delivered.
     */
    static String failing(String address) {
        return """
                <state id='s'><onentry><send event='e' id='x1' target='@'/></onentry>
                  <transition event='error.communication' cond="_event.sendid=='x1'" target='pass'/>
                  <transition event='*' target='fail'/></state>""".replace("@", address);
    }
}
