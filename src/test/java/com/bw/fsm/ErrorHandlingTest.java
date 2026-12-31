package com.bw.fsm;

import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.DatamodelFactory;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.bw.fsm.executableContent.Log;
import com.bw.fsm.tracer.DefaultTracer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.bw.fsm.FsmTestTool.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests that each failure raises exactly one error and that errors can't block a session.
 */
class ErrorHandlingTest {

    private static final List<String> NULL_DATAMODEL = List.of("null");

    /**
     * Runs the content in "onentry" and the invoke in a state and checks the result:<ul>
     * <li>aborted - The expected error was raised once, the remaining block was skipped.</li>
     * <li>continued - The expected error was raised once, the remaining block was executed.</li>
     * <li>noError - The expected error was not raised.</li>
     * <li>wrongError - The error was raised, but doesn't match the condition.</li>
     * <li>tooManyErrors - More than one error was raised.</li></ul>
     */
    private static void check(List<String> datamodels, String content, String invoke, String error, String cond, String expected) {
        final String document = """
                <scxml initial="s0" datamodel="{datamodel}">
                      <datamodel><data id="v" expr="1"/></datamodel>
                      <state id="s0">
                        <onentry>{content}<raise event="blockContinued"/></onentry>
                        <onentry><raise event="end"/></onentry>
                        <transition event="{error}" cond="{cond}" target="gotError"/>
                        <transition event="{error}" target="wrongError"/>
                        <transition event="*" target="noError"/>
                      </state>
                      <state id="gotError">
                        <transition event="error" target="tooManyErrors"/>
                        <transition event="blockContinued" target="continued"/>
                        <transition event="end" target="aborted"/>
                      </state>
                      <state id="invoking">{invoke}
                        <transition event="{error}" target="gotErrorOfInvoke"/>
                        <transition event="*" target="noError"/>
                      </state>
                      <state id="gotErrorOfInvoke">
                        <onentry><raise event="end"/></onentry>
                        <transition event="error" target="tooManyErrors"/>
                        <transition event="end" target="aborted"/>
                      </state>
                      <final id="aborted"/><final id="continued"/><final id="noError"/>
                      <final id="wrongError"/><final id="tooManyErrors"/>
                    </scxml>""";
        for (String datamodel : datamodels) {
            String xml = document.replace("{datamodel}", datamodel).replace("{content}", content).replace("{invoke}", invoke)
                    .replace("{error}", error).replace("{cond}", cond);
            if (!invoke.isEmpty())
                xml = xml.replace("initial=\"s0\"", "initial=\"invoking\"");
            assert_final(expected, xml, Map.of(), 5000);
        }
    }

    private static void check(String content, String invoke, String error, String cond, String expected) {
        check(get_datamodels(), content, invoke, error, cond, expected);
    }

    @Test
    void failing_expressions_raise_one_error() {
        final String[] contents = {
                "<script>v = nope</script>",
                "<script>v = nope; v = 2</script>",
                "<log expr='nope'/>",
                "<assign location='v' expr='nope'/>",
                "<foreach array='nope' item='i'><log expr='i'/></foreach>",
                // Not a collection
                "<foreach array='v' item='i'><log expr='i'/></foreach>",
                "<foreach array='true' item='i'/>",
                // Illegal variable name
                "<foreach array='[1]' item='1'/>",
                "<cancel sendidexpr='nope'/>",
        };
        for (String content : contents)
            check(content, "", "error.execution", "true", "aborted");
    }

    @Test
    void null_datamodel_executes_content() {
        final String xml = """
                <scxml initial="s0" {datamodel}>
                      <state id="s0">
                        <onentry>
                          <log label="Entered"/><log label="State" expr="'s0'"/>
                          <if cond="In('s1')"><raise event="fail"/>
                          <elseif cond="In('s0')"/><raise event="raised"/>
                          <else/><raise event="fail"/></if>
                        </onentry>
                        <onexit><raise event="exited"/></onexit>
                        <transition event="raised" target="s1"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id="s1">
                        <transition event="exited" target="s2"><raise event="moved"/></transition>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id="s2">
                        <transition event="moved" target="s3"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id="s3">
                        <onentry>
                          <send event="fail" id="canceled" delay="20ms"/>
                          <send event="delayed" delay="100ms"/>
                          <cancel sendid="canceled"/>
                        </onentry>
                        <transition event="delayed" target="s4"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id="s4">
                        <invoke><content><scxml initial="c" {datamodel}>
                          <final id="c"><onentry><send target="#_parent" event="fromChild"/></onentry></final>
                        </scxml></content></invoke>
                        <transition event="fromChild" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        // Without the attribute the null datamodel is used.
        for (String datamodel : new String[]{"", "datamodel=\"null\""})
            assert_passes(xml.replace("{datamodel}", datamodel));
    }

    @Test
    void null_datamodel_reports_unsupported_content() {
        final String[] aborted = {
                "<script>v = 1</script>",
                "<assign location='v' expr='1'/>",
                "<foreach array='[1]' item='i'><raise event='end'/></foreach>",
                "<cancel sendidexpr='1'/>",
                "<send eventexpr='1'/>",
                "<send event='e' delayexpr='1'/>",
                "<send event='e' namelist='v'/>",
                "<send event='e' idlocation='v'/>",
        };
        for (String content : aborted)
            check(NULL_DATAMODEL, content, "", "error.execution", "", "aborted");
        final String[] continued = {
                // Only "In" is supported. The condition is handled as "false".
                "<if cond='true'><raise event='end'/></if>",
                // Only the parameter is ignored.
                "<send event='e'><param name='p' expr='1'/></send>",
                "<send event='e'><param name='p' location='v'/></send>",
        };
        for (String content : continued)
            check(NULL_DATAMODEL, content, "", "error.execution", "", "continued");
    }

    @Test
    void null_datamodel_supports_only_a_single_in() {
        final String[][] tests = {
                // Active and inactive states
                {"In('invoking')", "aborted"},
                {" In( invoking ) ", "aborted"},
                {"In('s0')", "noError"},
        };
        for (String[] test : tests)
            check(NULL_DATAMODEL, "", "<onentry><if cond=\"" + test[0] + "\"><raise event=\"error.execution\"/>"
                    + "<else/><raise event=\"inactive\"/></if></onentry>", "error.execution", "", test[1]);
        final String[] conditions = {
                "In('invoking') and In('s0')",
                "In('invoking') and In('invoking')",
                "In('invoking') || In('s0')",
                "In('invoking') == false",
                "In('invoking') In('invoking')",
                "In('invoking'))",
                "In('invoking')'",
                "not In('s0')",
                "In('invoking'",
                "In('unknown')",
        };
        for (String cond : conditions) {
            // The condition is handled as "false".
            check(NULL_DATAMODEL, "", "<transition cond=\"" + cond + "\" target=\"noError\"/>",
                    "error.execution", "", "aborted");
            check(NULL_DATAMODEL, "", "<onentry><if cond=\"" + cond + "\"><raise event=\"active\"/></if></onentry>",
                    "error.execution", "", "aborted");
        }
    }

    @Test
    void failing_conditions_raise_one_error() {
        // The condition is handled as "false".
        final String[] contents = {
                "<if cond='nope'><raise event='end'/></if>",
                "<if cond='false'><raise event='end'/><elseif cond='nope'/><raise event='end'/><else/><log expr='v'/></if>",
        };
        for (String content : contents)
            check(content, "", "error.execution", "true", "continued");
    }

    @Test
    void failing_send_raises_one_error_with_send_id() {
        final String[] contents = {
                "<send id='sid' event='x' targetexpr='nope'/>",
                "<send id='sid' eventexpr='nope'/>",
                "<send id='sid' event='x' typeexpr='nope'/>",
                "<send id='sid' event='x' delayexpr='nope'/>",
                "<send id='sid' event='x' type='unknown-type'/>",
                "<send id='sid' event='x' type='unknown-type' delay='1s'/>",
                "<send id='sid' event='x' target='illegal target'/>",
        };
        for (String content : contents)
            check(content, "", "error.execution", "_event.sendid == 'sid'", "aborted");
        // W3C: The parameter is ignored, the event is sent without it.
        check("<send event='end' target='#_internal'><param name='p' expr='nope'/></send>", "",
                "error.execution", "true", "aborted");
    }

    @Test
    void send_to_unknown_session_raises_one_communication_error() {
        final String[] targets = {
                // Session doesn't exist
                "#_scxml_4711000",
                // No session was invoked with this id
                "#_unknownInvokeId",
                // This session was not invoked and has no parent.
                "#_parent",
        };
        for (String target : targets)
            check("<send id='sid' event='x' target='" + target + "'/>", "", "error.communication",
                    "_event.sendid == 'sid'", "aborted");
    }

    @Test
    void failing_invoke_raises_one_error() {
        final String[] invokes = {
                "<invoke type='scxml' srcexpr='nope'/>",
                "<invoke typeexpr='nope'/>",
                "<invoke type='scxml'><content expr='nope'/></invoke>",
                // Unsupported type
                "<invoke type='unknown-type' src='file:tests/data/simple.scxml'/>",
                "<invoke typeexpr='\"unknown-type\"'/>",
                // Nothing to invoke
                "<invoke type='scxml'/>",
        };
        for (String invoke : invokes)
            check("", invoke, "error.execution", "true", "aborted");
        final String[] not_startable = {
                "<invoke type='scxml' src='file:doesNotExist.scxml'/>",
                "<invoke type='scxml' src='doesNotExist.scxml'/>",
                "<invoke type='scxml' src='unknown.extension'/>",
                "<invoke type='scxml'><content>No SCXML</content></invoke>",
                // Unknown state
                "<invoke type='scxml'><content><scxml initial='nowhere'><final id='f'/></scxml></content></invoke>",
                "<invoke type='scxml'><content><scxml><state id='s'><transition event='x' target='nowhere'/></state></scxml></content></invoke>",
        };
        for (String invoke : not_startable)
            check("", invoke, "error.communication", "true", "aborted");
    }

    @Test
    void legal_content_raises_no_error() {
        final String[] contents = {
                "<script/>",
                "<script>v = [1,2,3,4]</script>",
                "<log expr='[1,2]'/>",
                "<log label='only label'/>",
                "<log label='only label' expr=''/>",
                "<foreach array='[]' item='i'/>",
                "<foreach array='[1,2]' item='i' index='n'><log expr='i + n'/></foreach>",
                "<script>v = {'a':1}</script><log expr='v'/>",
                "<send event='x' delay='10s' id='sid'/><cancel sendid='sid'/>",
        };
        for (String content : contents)
            check(content, "", "error", "true", "noError");
    }

    private static final String COUNT = "<transition event=\"error.execution\"><assign location=\"n\" expr=\"n + 1\"/>";
    private static final String UNKNOWN = "<transition cond=\"unknown == 1\" target=\"fail\"/>";
    private static final String FAILING = "<onentry><script>unknown + 1</script></onentry>";

    /**
     * Runs the states inside a parent state. The event "check" is sent after 60 ms. It has to be handled and the
     * condition has to be true.<br>
     * The number of handled "error.execution" is available as "n".
     *
     * @param limit  The error limit or null.
     * @param events Events that are sent from outside.
     */
    private static void check_errors(String limit, String states, String condition, String... events) {
        final String document = """
                <scxml initial="p" datamodel="{datamodel}">
                      <datamodel><data id="n" expr="0"/><data id="x" expr="0"/></datamodel>
                      <state id="p" initial="s0">
                        <onentry><send event="check" id="check" delay="60ms"/></onentry>
                        <transition event="check" cond="{condition}" target="pass"/>
                        <transition event="check" target="fail"/>
                        {states}
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        for (String datamodel : get_datamodels())
            assert_final("pass", document.replace("{states}", states).replace("{condition}", condition)
                            .replace("{datamodel}", datamodel).replace("$DATAMODEL", datamodel),
                    limit == null ? Map.of() : Map.of(FsmExecutor.ERROR_LIMIT_OPTION, limit), 2000, events);
    }

    /**
     * Errors that cause new errors must not block the session.
     */
    @Test
    void endless_errors_are_stopped() {
        for (String states : new String[]{
                // Condition without event
                "<state id=\"s0\">" + UNKNOWN + COUNT + "</transition></state>",
                // The condition is checked for the error
                "<state id=\"s0\"><onentry><raise event=\"start\"/></onentry>"
                        + UNKNOWN.replace("cond", "event=\"start error\" cond") + COUNT + "</transition></state>",
                // The error handler raises an event
                "<state id=\"s0\"><onentry><raise event=\"a\"/></onentry>"
                        + UNKNOWN.replace("cond", "event=\"a\" cond") + COUNT + "<raise event=\"a\"/></transition></state>",
                // States are changed
                "<state id=\"s0\">" + UNKNOWN + COUNT.replace("<transition ", "<transition target=\"s1\" ")
                        + "</transition></state><state id=\"s1\"><transition target=\"s0\"/></state>",
                // The error handler fails
                "<state id=\"s0\">" + FAILING + COUNT + "<if cond=\"unknown == 1\"/></transition></state>",
                // onentry fails
                "<state id=\"s0\">" + FAILING + COUNT.replace("<transition ", "<transition target=\"s0\" ")
                        + "</transition></state>",
                // The error handler sends an event
                "<state id=\"s0\">" + UNKNOWN + COUNT + "<send event=\"a\"/></transition></state>",
                // The error handler sends an event later
                "<state id=\"s0\">" + UNKNOWN + COUNT + "<send event=\"a\" delay=\"2ms\"/></transition></state>"}) {
            check_errors(null, states, "n == 10");
            check_errors("3", states, "n == 3");
        }
    }

    @Test
    void only_errors_without_external_events_are_limited() {
        final Object[][] tests = {
                {9, null, 9}, {10, null, 10}, {25, null, 10}, {25, "0", 25}, {25, "20", 20}
        };
        for (Object[] test : tests)
            check_errors((String) test[1], "<state id=\"s0\">" + FAILING.repeat((int) test[0]) + COUNT + "</transition></state>",
                    "n == " + test[2]);

        // The count starts again with each event from outside.
        check_errors(null, "<state id=\"s0\">" + UNKNOWN + COUNT + "</transition></state>", "n == 30", "a", "b");

        // Without an endless loop it also starts again if the session waits.
        // The errors are caused by a delayed send or by an event of the session itself.
        final String repeated = """
                <state id="s0">
                      <onentry><cancel sendid="check"/>{send}</onentry>
                      <transition event="a"><script>unknown + 1</script></transition>
                      {COUNT}<if cond="n == 12"><send event="check"/><else/>{send}</if></transition>
                    </state>""";
        for (String send : new String[]{
                "<send event=\"e\" target=\"illegal\" delay=\"1ms\"/>", "<send event=\"a\" delay=\"1ms\"/>"})
            check_errors("4", repeated.replace("{send}", send).replace("{COUNT}", COUNT), "n == 12");

        // Other events are not limited, even if they have the same name.
        final String raised = "<raise event=\"error.execution\"/><raise event=\"b\"/>".repeat(25);
        check_errors(null, "<state id=\"s0\"><onentry>" + raised + "</onentry>" + COUNT
                        + "</transition><transition event=\"b\"><assign location=\"x\" expr=\"x + 1\"/></transition></state>",
                "n == 25 &amp;&amp; x == 25");
    }

    /**
     * Invoked sessions have the same limit.
     */
    @Test
    void error_limit_is_used_by_invoked_sessions() {
        final String states = """
                <state id="s0">
                      <onentry><cancel sendid="check"/></onentry>
                      <invoke type="scxml"><content>
                        <scxml initial="c" datamodel="$DATAMODEL">
                          <datamodel><data id="n" expr="0"/></datamodel>
                          <state id="c">
                            <onentry><send event="end" delay="10ms"/></onentry>
                            <transition cond="unknown == 1" target="end"/>
                            {COUNT}</transition>
                            <transition event="end" target="end"/>
                          </state>
                          <final id="end"><donedata><param name="n" expr="n"/></donedata></final>
                        </scxml>
                      </content></invoke>
                      <transition event="done.invoke">
                        <assign location="x" expr="_event.data.n"/><send event="check"/>
                      </transition>
                    </state>""";
        check_errors("4", states.replace("{COUNT}", COUNT), "x == 4");
    }

    /**
     * The error of a delayed send has to be handled immediately, even if the session waits for
     * an external event. No other event must be visible.
     */
    @Test
    void failing_delayed_send_raises_one_error() {
        final String document = """
                <scxml initial="s0" datamodel="{datamodel}">
                      <state id="s0">
                        <onentry><send event="x" id="sid" target="{target}" delay="20ms"/></onentry>
                        <transition event="{error}" cond="_event.sendid == 'sid'" target="s1"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id="s1">
                        <onentry><send event="end" delay="50ms"/></onentry>
                        <transition event="end" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        final String[][] tests = {
                {"#_scxml_4711000", "error.communication"},
                {"#_parent", "error.communication"},
                {"#_unknownInvoke", "error.communication"},
                {"illegal", "error.execution"},
        };
        for (String datamodel : get_datamodels())
            for (String[] test : tests)
                assert_passes(document.replace("{datamodel}", datamodel).replace("{target}", test[0]).replace("{error}", test[1]));
    }

    @Test
    void log_contains_label_and_value() throws Exception {
        final String[][] tests = {
                {"", "'pass'", "pass"},
                {"Outcome", "'pass'", "Outcome: pass"},
                {"Outcome", "3 + 4", "Outcome: 7"},
                // Labels of the W3C tests.
                {"type is ", "'x'", "type is: x"},
                {"value of Var 1 is: ", "1", "value of Var 1 is: 1"},
                {"a:b", "1", "a:b: 1"},
                {"Outcome", "''", "Outcome: "},
                {"only label ", "", "only label"},
                {"only label:", "", "only label:"},
        };
        for (String name : get_datamodels()) {
            final Datamodel datamodel = DatamodelFactory.create_datamodel(name, new GlobalData(new DefaultTracer()), Map.of());
            for (String[] test : tests)
                assertEquals(test[2], new Log(test[0], source(test[1])).get_message(datamodel), name);
            assertThrows(Exception.class, () -> new Log("label", source("unknown")).get_message(datamodel), name);
        }
    }

    /**
     * Runs the document in all datamodels, with and without strict mode.
     */
    private static void check_pass(String xml) {
        for (String datamodel : get_datamodels())
            for (Map<String, String> options : List.of(Map.<String, String>of(), STRICT))
                assert_final("pass", xml.replace("$DATAMODEL", datamodel), options, 2000);
    }

    /**
     * The data of the root element gets its value once at the start, with and without "initial".
     */
    @Test
    void top_level_data_is_initialized_with_all_bindings() {
        final String document = """
                <scxml datamodel="$DATAMODEL" binding="{binding}" {initial}>
                      <datamodel><data id="n" expr="3"/><data id="x" expr="0"/><data id="empty"/></datamodel>
                      <script>x = n + 1; n = 10</script>
                      <state id="s0">
                        <transition event="error" target="fail"/>
                        <transition cond="n == 10 &amp;&amp; x == 4" target="s1"/>
                        <transition target="fail"/>
                      </state>
                      <state id="s1">
                        <datamodel><data id="m" expr="n + 1"/></datamodel>
                        <onentry><assign location="x" expr="m"/><assign location="m" expr="0"/></onentry>
                        <transition event="error" target="fail"/>
                        <transition cond="x == {m}" target="s2"/>
                        <transition target="fail"/>
                      </state>
                      <state id="s2">
                        <onentry><raise event="back"/></onentry>
                        <transition event="back" cond="n == 10 &amp;&amp; m == 0" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        // The data of states is evaluated before the script or if the state is entered.
        for (String[] binding : new String[][]{{"early", "4"}, {"late", "11"}})
            for (String initial : new String[]{"", "initial='s0'"})
                check_pass(document.replace("{binding}", binding[0]).replace("{m}", binding[1]).replace("{initial}", initial));
    }

    /**
     * The id can be stored at all locations that can be used by "assign".
     */
    @Test
    void idlocation_supports_all_locations() {
        final String document = """
                <scxml datamodel="$DATAMODEL">
                      <datamodel>
                        <data id="v" expr="0"/><data id="list" expr="[1,2,3]"/><data id="m" expr="{'id':0,'list':[1,2]}"/>
                      </datamodel>
                      <state id="it's">
                        <onentry><send event="timeout" delay="500ms"/>{content}</onentry>{invoke}
                        <transition event="{event}" cond="_event.{id} == {location} &amp;&amp; _event.{id} != 0" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        final String[] locations = {
                "v",
                "unknown",
                "m.id",
                "m['id']",
                "m.other",
                "m.list[1]",
                "list[1]",
        };
        final String[][] tests = {
                {"<send event='y' idlocation=\"$L\"/>", "", "y", "sendid"},
                {"",
                        "<invoke type='scxml' idlocation=\"$L\"><content><scxml><final/></scxml></content></invoke>",
                        "done.invoke",
                        "invokeid"},
        };
        for (String location : locations)
            for (String[] test : tests)
                check_pass(document.replace("{content}", test[0]).replace("{invoke}", test[1]).replace("{event}", test[2])
                        .replace("{id}", test[3]).replace("{location}", location).replace("$L", location));
    }

    /**
     * W3C: If the evaluation of the arguments fails, the message has to be discarded and the
     * external service must not be started.
     */
    @Test
    void failed_idlocation_stops_send_and_invoke() {
        final String document = """
                <scxml datamodel="$DATAMODEL">
                      <datamodel><data id="v" expr="0"/></datamodel>
                      <state id="s0">
                        <onentry><send event="end" delay="60ms"/>{content}</onentry>{invoke}
                        <transition event="error.execution" cond="{condition}"><assign location="v" expr="1"/></transition>
                        <transition event="end" cond="v == 1" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        for (String location : new String[]{"unknown.id", "5", "v +", "_sessionid", "_event", "_ioprocessors.id"}) {
            // The errors of "send" contain the id.
            check_pass(document.replace("{condition}", "v == 0 &amp;&amp; _event.sendid &gt; 's0.'").replace("{invoke}", "")
                    .replace("{content}", "<send event='y' idlocation='" + location + "'/><raise event='continued'/>"));
            check_pass(document.replace("{condition}", "v == 0").replace("{content}", "").replace("{invoke}",
                    "<invoke type='scxml' idlocation='" + location + "'><content><scxml><final/></scxml></content></invoke>"));
        }
    }

    /**
     * W3C 5.10: Any attempt to change the value of a system variable has to fail with an error.
     */
    @Test
    void elements_can_not_change_system_variables() {
        final String document = """
                <scxml datamodel="{datamodel}" binding="{binding}">
                      <datamodel><data id="n" expr="0"/><data id="x" expr="0"/></datamodel>
                      <state id="s0">
                        <datamodel>{data}</datamodel>
                        <onentry><send event="check" delay="60ms"/>{content}</onentry>{invoke}
                        <transition event="error.execution" cond="_event.name == 'error.execution'"><assign location="n" expr="n + 1"/></transition>
                        <transition event="check" cond="n == 1 &amp;&amp; _sessionid != -77 &amp;&amp; _sessionid &gt; 1 &amp;&amp; _ioprocessors.scxml.location != ''" target="pass"/>
                        <transition event="check" target="fail"/>
                      </state>
                      <final id="pass"/><final id="fail"/>
                    </scxml>""";
        final String[][] tests = {
                {"<data id='_sessionid' expr='-77'/>", "", ""},
                {"<data id='_sessionid'>-77</data>", "", ""},
                {"<data id='_sessionid'/>", "", ""},
                {"<data id='_ioprocessors' expr='-77'/>", "", ""},
                // The name is protected before the first event is processed.
                {"<data id='_event' expr='-77'/>", "", ""},
                {"", "<assign location='_sessionid' expr='-77'/>", ""},
                {"", "<foreach array='[-77]' item='_sessionid'/>", ""},
                {"", "<foreach array='[1,2]' item='x' index='_sessionid'/>", ""},
                {"", "<foreach array='[1,2]' item='x' index='_event'/>", ""},
                {"", "<send event='y' idlocation='_sessionid'/>", ""},
                {"", "<send event='y' idlocation='_event'/>", ""},
                {"",
                        "",
                        "<invoke type='scxml' idlocation='_sessionid'><content><scxml><final/></scxml></content></invoke>"},
        };
        for (String datamodel : get_datamodels())
            for (String binding : new String[]{"early", "late"})
                for (String[] test : tests)
                    assert_final("pass", document.replace("{datamodel}", datamodel).replace("{binding}", binding)
                            .replace("{data}", test[0]).replace("{content}", test[1]).replace("{invoke}", test[2]), Map.of(), 2000);
    }

    /**
     * Such documents are illegal, but the default is only needed if the state was not active before.
     */
    @Test
    void history_without_default_is_reported() {
        final String[] documents = {
                // As target of a transition
                "<scxml><state id='s'><transition target='h'/></state>"
                        + "<state id='a'><history id='h'/><state id='a1'/></state></scxml>",
                // As initial state
                "<scxml initial='a'><state id='a' initial='h'><history id='h' type='deep'/><state id='a1'/></state></scxml>"
        };
        for (String xml : documents) {
            final ByteArrayOutputStream output = new ByteArrayOutputStream();
            com.bw.fsm.Log.setLogStream(new PrintStream(output, true, StandardCharsets.UTF_8));
            try {
                assert_final("", xml, Map.of(), 5000);
            } finally {
                com.bw.fsm.Log.releaseStream();
            }
            final String log = output.toString(StandardCharsets.UTF_8);
            assertTrue(log.contains("SM terminated: History 'h' has no default transition, but state 'a' was not active before"), log);
            assertFalse(log.contains("Exception"), log);
        }

        assert_final("pass", """
                <scxml initial="a">
                  <state id="a" initial="a1"><history id="h"/>
                    <state id="a1"><transition event="next" target="a2"/></state>
                    <state id="a2"><transition event="next" target="b"/><transition event="end" target="pass"/></state>
                  </state>
                  <state id="b"><transition event="next" target="h"/></state>
                  <final id="pass"/>
                </scxml>""", Map.of(), 5000, "next", "next", "next", "end");
    }

    @Test
    void unknown_session_is_reported_except_for_cancel() {
        final GlobalData global = new GlobalData(new DefaultTracer());
        global.executor = new FsmExecutor(false);
        assertFalse(global.executor.send_to_session(4711000, Event.new_simple("x")));

        final ScxmlEventIOProcessor processor = new ScxmlEventIOProcessor();
        final String target = processor.get_location(4711000);
        // An invoked session can finish at any time, so it's legal to cancel a finished session.
        assertTrue(processor.send(global, target, Event.new_simple(Fsm.EVENT_CANCEL_SESSION)));
        assertTrue(global.internalQueue.isEmpty());

        assertFalse(processor.send(global, target, Event.new_simple("x")));
        assertEquals("error.communication", global.internalQueue.dequeue().name);
        assertTrue(global.internalQueue.isEmpty());
    }

    @Test
    void delays_are_parsed() {
        final Object[][] tests = {
                {"6.7s", 6700L}, {"0.5d", 12 * 60 * 60 * 1000L}, {"1m", 60 * 1000L}, {"0.001s", 1L}, {"6.7S", 6700L},
                {"0.5D", 12 * 60 * 60 * 1000L}, {"1M", 60 * 1000L}, {"0.001S", 1L}, {"x1S", -1L}, {"1Sx", -1L},
                // More than 24 days
                {"100d", 100 * 24 * 60 * 60 * 1000L}
        };
        for (Object[] test : tests)
            assertEquals(test[1], ExecutableContent.parse_duration_to_milliseconds((String) test[0]), (String) test[0]);
    }
}
