package com.bw.fsm.datamodel.ecma;

import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.Fsm;
import com.bw.fsm.ParamPair;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.eventIoProcessor.ScxmlEventIOProcessor;
import com.bw.fsm.tracer.DefaultTracer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.bw.fsm.FsmTestTool.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ECMAScriptDatamodelTest {

    @BeforeEach
    void check_availability() {
        assumeTrue(is_ecma_available());
    }

    private static ECMAScriptDatamodel new_datamodel(boolean strict) {
        final var ec = new ECMAScriptDatamodel(new GlobalData(new DefaultTracer()));
        if (strict)
            ec.set_option("ecma:strict", "");
        ec.add_functions(new Fsm());
        return ec;
    }

    private static ECMAScriptDatamodel new_datamodel() {
        return new_datamodel(false);
    }

    /**
     * Creates a datamodel with all system variables.
     */
    private static ECMAScriptDatamodel new_with_system_variables(boolean strict) {
        final var ec = new_datamodel(strict);
        ec.initialize_read_only(Datamodel.SESSION_ID_VARIABLE_NAME, new Data.Integer(1));
        ec.initialize_read_only(Datamodel.SESSION_NAME_VARIABLE_NAME, new Data.String("test"));
        ec.global_data.io_processors.put("scxml", new ScxmlEventIOProcessor());
        ec.set_ioprocessors();
        return ec;
    }

    /**
     * Creates "{k: 1, inner: {a: [2,3]}}"
     */
    private static Data create_test_map() {
        final Data array = new Data.Array(new ArrayList<>(List.of(new Data.Integer(2), new Data.Integer(3))));
        return new Data.Map(Map.of("k", new Data.Integer(1), "inner", new Data.Map(Map.of("a", array))));
    }

    private static void set_test_event(ECMAScriptDatamodel ec, String name) {
        final Event event = Event.new_simple(name);
        event.param_values = List.of(new ParamPair("k", create_test_map()));
        ec.set_event(event);
    }

    private static void assert_conditions(ECMAScriptDatamodel ec, String... conditions) {
        for (String condition : conditions)
            assertTrue(assertDoesNotThrow(() -> ec.execute_condition(source(condition)), condition), condition);
    }

    private static Data execute_all(ECMAScriptDatamodel ec, String script) {
        final Data result = ec.execute(source(script));
        assertFalse(result instanceof Data.Error, () -> script + " results in " + result);
        return result;
    }

    /**
     * W3C 5.10: Any attempt to change the value of a system variable has to fail with an error.
     */
    @Test
    void system_variables_are_read_only() {
        final String snapshot = """
                [typeof _event, _event.name, _event.type, JSON.stringify(_event.data),
                'extra' in _event, _sessionid, _name, typeof _ioprocessors, Object.keys(_ioprocessors),
                _ioprocessors.scxml.location, Object.keys(_ioprocessors.scxml)].join()""";
        for (boolean strict : new boolean[]{false, true}) {
            final Object[][] tests = {
                    {"_sessionid = 77", true},
                    {"_sessionid++", true},
                    {"_name = 'x'", true},
                    {"_ioprocessors = 5", true},
                    {"_event = 5", true},
                    {"this._event = 5", true},
                    {"var _event = 5", true},
                    {"let _event = 5", true},
                    {"const _name = 5", true},
                    {"class _sessionid {}", true},
                    {"let a = 1, _event = 5", true},
                    {"let {_event} = {_event: 5}", true},
                    {"function _name() {}", true},
                    {"Object.defineProperty(this, '_name', {value: 'x'})", true},
                    // Members
                    {"_event.name = 'x'", true},
                    {"_event['name'] = 'x'", true},
                    {"_event.data = 5", true},
                    {"_event.extra = 1", true},
                    {"delete _event.data", true},
                    {"Object.defineProperty(_event, 'extra', {value: 1})", true},
                    {"Object.setPrototypeOf(_event, {extra: 1})", true},
                    {"var e = _event; e.name = 'x'", true},
                    {"_ioprocessors.extra = 1", true},
                    {"delete _ioprocessors.scxml", true},
                    {"_ioprocessors.scxml.location = 'x'", true},
                    {"_ioprocessors['scxml'].extra = 1", true},
                    // Without strict mode, JavaScript ignores these.
                    {"delete _event", strict},
                    {"delete this._sessionid", strict},
            };
            for (Object[] test : tests) {
                final String script = (String) test[0];
                final String hint = script + ", strict: " + strict;
                final var ec = new_with_system_variables(strict);
                set_test_event(ec, "first");
                final Data expected = ec.execute_expression(source(snapshot));
                assertFalse(expected instanceof Data.Error, hint);

                final Data result = ec.execute(source(script));
                assertEquals(test[1], result instanceof Data.Error, hint);
                assertEquals(expected, ec.execute_expression(source(snapshot)), hint);

                // The next events are still available.
                set_test_event(ec, "second");
                assertTrue(assertDoesNotThrow(() -> ec.execute_condition(source("_event.name === 'second'")), hint), hint);
            }
        }
    }

    @Test
    void system_variables_can_be_read() {
        for (boolean strict : new boolean[]{false, true}) {
            final var ec = new_with_system_variables(strict);
            // W3C 5.10: _event is not bound before the first event, but the name is protected.
            assert_conditions(ec, "typeof _event === 'undefined'", "typeof _sessionid === 'number' && _name === 'test'");
            assertInstanceOf(Data.Error.class, ec.execute(source("let _event = 5")));

            set_test_event(ec, "first");
            final String[] scripts = {
                    "var e = _event; var data = _event.data; e === _event",
                    "_event.name === 'first' && 'name' in _event && !('extra' in _event)",
                    "_event.sendid === undefined",
                    "Object.keys(_ioprocessors).join() === 'scxml'",
                    "(function() { var r = ''; for (var k in _ioprocessors) { r += k; } return r; })() === 'scxml'",
                    "_ioprocessors['scxml'].location === _ioprocessors.scxml.location",
                    "typeof _ioprocessors.scxml.location === 'string'",
                    // Local variables are something else.
                    "{ let _event = 5; } _event.name === 'first'",
                    "(function() { let _event = 5; return _event; })() === 5",
                    "(function(_event) { _event = 5; return _event; })(1) === 5",
                    // The data belongs to the script.
                    "(function() { data.k.a = 5; data.extra = 1; return _event.data.k.a; })() === 5",
            };
            for (String script : scripts)
                assertEquals(Data.Boolean.TRUE, ec.execute(source(script)), script + ", strict: " + strict);

            // Old events are not changed by new ones.
            set_test_event(ec, "second");
            assert_conditions(ec, "e.name === 'first' && _event.name === 'second' && _event.data.extra === undefined");
            // The complete event can be sent to other sessions.
            final var event = assertInstanceOf(Data.Map.class, ec.execute_expression(source("_event")));
            assertEquals(new Data.String("second"), event.values.get("name"));
            assertTrue(event.values.containsKey("data"));
        }
    }

    @Test
    void integers_are_numbers() {
        final var ec = new_datamodel();
        ec.set("i", new Data.Integer(1), true);
        ec.set("negative", new Data.Integer(-5_000_000_000L), true);
        ec.set("max", new Data.Integer(9007199254740991L), true);
        ec.set("min", new Data.Integer(-9007199254740991L), true);
        // Not exactly representable by a number.
        ec.set("big", new Data.Integer(9007199254740993L), true);
        ec.set("smallest", new Data.Integer(Long.MIN_VALUE), true);
        assert_conditions(ec, 
                "i === 1",
                "i + 1 === 2",
                "i / 2 === 0.5",
                "JSON.stringify([i]) === '[1]'",
                "negative === -5000000000",
                "max === Number.MAX_SAFE_INTEGER",
                "min === Number.MIN_SAFE_INTEGER",
                "big === 9007199254740993n",
                "smallest === -9223372036854775808n");
        // Integers keep their value if they are converted back.
        for (String name : new String[]{"i", "big", "smallest"})
            assertInstanceOf(Data.Integer.class, ec.get_by_location(name), name);
        assertEquals(new Data.Integer(9007199254740993L), ec.get_by_location("big"));
    }

    @Test
    void maps_are_plain_objects() {
        final var ec = new_datamodel();
        ec.set("o", create_test_map(), true);
        ec.set("special", new Data.Map(Map.of("__proto__", new Data.Integer(1), "7", new Data.Integer(2))), true);
        assertEquals(create_test_map(), ec.get_by_location("o"));
        assert_conditions(ec, 
                "o.k === 1",
                "o['inner'].a[1] === 3",
                "'k' in o && !('x' in o)",
                "Object.keys(o).sort().join() === 'inner,k'",
                "JSON.stringify(o.inner) === '{\"a\":[2,3]}'",
                "Object.keys(special).length === 2 && special[7] === 2",
                "Object.getPrototypeOf(special) === Object.prototype",
                // Members can be modified
                "(o.k = 5) === 5 && o.k === 5");
    }

    @Test
    void results_of_actions_can_be_used() {
        final var ec = new_datamodel();
        ec.global_data.actions.add_action("test", (arguments, global) ->
                arguments.isEmpty() ? new Data.Integer(41) : create_test_map());
        ec.add_functions(new Fsm());
        assert_conditions(ec, "test() + 1 === 42", "test('map').inner.a.length === 2");
    }

    /**
     * Executes "foreach array='array' item='item' index='index'" with the script as content.
     */
    private static boolean for_each(ECMAScriptDatamodel ec, String array, String script) {
        return ec.execute_for_each(source(array), "item", "index", () -> !(ec.execute(source(script)) instanceof Data.Error));
    }

    @Test
    void foreach_supports_all_types() {
        final String[][] tests = {
                {"['a','b']", "r += item", "r === 'ab'"},
                {"[\"it's\", 'a\"b', 'x;y', '', '1']", "r += item + '|'", "r === \"it's|a\\\"b|x;y||1|\""},
                {"[{k:1},{k:2}]", "r += item.k", "r === '12'"},
                {"[[1,2],[3]]", "r += item.length", "r === '21'"},
                {"[1, '1', true, null, undefined, {}]",
                        "r += typeof item + ' '",
                        "r === 'number string boolean object undefined object '"},
                {"[-1.5, 1e21, NaN]", "r += item + ' '", "r === '-1.5 1e+21 NaN '"},
                {"['a','b','c']", "r += index", "r === '012'"},
                // W3C: equivalent to item = array[index], the value could be undefined.
                {"[1,,3]", "r += index + ':' + item + ' '", "r === '0:1 1:undefined 2:3 '"},
                {"[]", "r += 'x'", "r === ''"},
        };
        for (String[] test : tests) {
            for (boolean strict : new boolean[]{false, true}) {
                final var ec = new_datamodel(strict);
                ec.set("r", new Data.String(""), true);
                assertTrue(for_each(ec, test[0], test[1]), test[0]);
                assert_conditions(ec, test[2]);
                assertTrue(ec.global_data.internalQueue.isEmpty());
            }
        }
    }

    @Test
    void foreach_item_is_the_element_of_the_array() {
        var ec = new_datamodel();
        // The item can also be declared by a script.
        execute_all(ec, "var item, a = [{k:1}]");
        execute_all(ec, "let index_sum = 0");
        assertTrue(for_each(ec, "a", "item.k = 5"));
        assert_conditions(ec, "a[0].k === 5", "item === a[0]");
        // An assignment to the item doesn't modify the array.
        assertTrue(for_each(ec, "a", "item = 7"));
        assert_conditions(ec, "a[0].k === 5", "item === 7");

        ec = new_datamodel();
        execute_all(ec, "let item = 0");
        ec.set("r", new Data.String(""), true);
        assertTrue(for_each(ec, "['a','b']", "r += item"));
        assert_conditions(ec, "r === 'ab'");
    }

    /**
     * W3C: Modifications to the collection during the execution of "foreach" must not affect the
     * iteration behavior.
     */
    @Test
    void foreach_array_can_be_modified_by_the_content() {
        for (String script : new String[]{
                "a.push(3)", "a.length = 0", "a.shift()", "a[1] = 7", "a = null", "a = [7,8,9]"}) {
            final var ec = new_datamodel();
            ec.set("r", new Data.String(""), true);
            execute_all(ec, "var a = [1,2]");
            assertTrue(for_each(ec, "a", "r += item; if (index === 0) { " + script + " }"), script);
            assert_conditions(ec, "r === '12'");
        }
    }

    @Test
    void foreach_can_be_nested_and_stopped() {
        final var ec = new_datamodel();
        ec.set("r", new Data.String(""), true);
        execute_all(ec, "var a = ['x','y']");
        assertTrue(ec.execute_for_each(source("a"), "outer", "", () ->
                ec.execute_for_each(source("a"), "inner", "", () -> {
                    execute_all(ec, "r += outer + inner + ' '");
                    return true;
                })));
        assert_conditions(ec, "r === 'xx xy yx yy '");

        final int[] count = {0};
        assertFalse(ec.execute_for_each(source("a"), "item", "", () -> {
            ++count[0];
            return false;
        }));
        assertEquals(1, count[0]);

        // A value that can't be read
        assertFalse(for_each(ec, "Object.defineProperty([1], 0, {get() { throw 'failed'; }})", "r = ''"));
        assertEquals("error.execution", ec.global_data.internalQueue.dequeue().name);
        assertTrue(ec.global_data.internalQueue.isEmpty());
    }

    /**
     * Runs a session in state "main" with the given data elements and content. The session has to
     * reach state "pass".
     */
    private static void assert_content(String data, String content) {
        for (Map<String, String> options : List.of(Map.<String, String>of(), STRICT))
            assert_final("pass", "<scxml initial='main' datamodel='ecmascript'><datamodel>" + data + "</datamodel>"
                    + "<state id='main'>" + content + "<transition event='*' target='fail'/></state>"
                    + "<final id='pass'/><final id='fail'/></scxml>", options, 5000);
    }

    /**
     * W3C: The Processor must accept any ECMAScript expression as a value expression.
     */
    @Test
    void data_supports_all_expressions() {
        final String[][] tests = {
                {"function(a) {return a + 1;}", "x(2) === 3"},
                {"(a) => a + 1", "x(2) === 3"},
                {"{k:1}", "x.k === 1"},
                {"{k:1, l:{m:[2]}}", "x.k === 1 &amp;&amp; x.l.m[0] === 2"},
                {"{}", "typeof x === \"object\""},
                {"[1,2]", "x.length === 2"},
                {"1, 2", "x === 2"},
                {"5 // comment", "x === 5"},
                // Worked before, but are statements
                {"5;", "x === 5"},
                {"var y = 4; y + 1", "x === 5"},
        };
        for (String[] test : tests)
            assert_content("<data id='x' expr='" + test[0] + "'/>", "<transition cond='" + test[1] + "' target='pass'/>");
        // JSON as content
        assert_content("<data id='x'>{ \"k\" : 1, \"l\" : [2] }</data>",
                "<transition cond='x.k === 1 &amp;&amp; x.l[0] === 2' target='pass'/>");
        // Illegal values are still undefined and raise the error.
        for (String expression : new String[]{"1 +", "nope", "{k:}", "function("})
            assert_content("<data id='x' expr='" + expression + "'/>",
                    "<transition event='error.execution' cond='x === undefined' target='pass'/>");
    }

    /**
     * W3C: The content of data is JSON or a space-normalized string.
     */
    @Test
    void text_of_data_is_converted() {
        final String[][] tests = {
                {"this  is \n a text", "x === \"this is a text\""},
                {"main", "x === \"main\""},
                {"5 +  ", "x === \"5 +\""},
                {"{k:  }", "x === \"{k: }\""},
                {"a &lt;  b", "x === \"a &lt; b\""},
                {"return  5;", "x === \"return 5;\""},
                {"{ \"k\" : 1 }", "x.k === 1"},
                {"[1, 2, 3]", "x instanceof Array &amp;&amp; x[2] === 3"},
                {"\"a  b\"", "x === \"a  b\""},
                {"123", "x === 123"},
                {"null", "x === null"},
                // XML is not supported and not modified.
                {"<a>b  c</a>", "x === \"&lt;a>b  c&lt;/a>\""},
                // JavaScript literals are not JSON, but were always supported.
                {"['a', 'b']", "x[1] === \"b\""},
                {"{k:1}", "x.k === 1"},
                {"'a  b'", "x === \"a  b\""},
                {"function(a) {return a + 1;}", "x(2) === 3"},
        };
        // An error would be the first event.
        for (String[] test : tests)
            assert_content("<data id='x'>" + test[0] + "</data>",
                    "<onentry><raise event='e'/></onentry><transition event='e' cond='" + test[1] + "' target='pass'/>");
    }

    /**
     * Functions and objects that contain itself can't be converted to Data.
     */
    @Test
    void functions_and_cyclic_objects_can_be_used() {
        final String[] scripts = {
                "f = function(a) {return a + 1;}",
                "f = function(a) {return a + 1;}; f",
                "f = (a) => a + 1",
                "f = (a) => a + 1; o = {f:f, k:1}",
                "f = (a) => a + 1; o = {k:1}; o.me = o",
                "f = (a) => a + 1; o = [1]; o.push(o); o",
                "f = class { constructor() {} }; f = (a) => a + 1; class C {}; C",
        };
        for (String script : scripts)
            assert_content("<data id='f'/><data id='o'/>",
                    "<onentry><script>" + script.replace("=>", "=&gt;") + "</script><log expr='f'/><log expr='o'/><raise event='e'/></onentry>"
                            + "<transition event='e' cond='f(1) === 2' target='pass'/>");

        final var ec = new_datamodel();
        final String[][] tests = {
                // The same object twice is no cycle.
                {"var s = {k:1}; [s, s]", "[{'k':1},{'k':1}]"},
                {"var c = {}; c.me = c; [1, c, 2]", "[1,{},2]"},
                {"var a = [1]; a.push(a, 2); a", "[1,null,2]"},
        };
        for (String[] test : tests)
            assertEquals(test[1], execute_all(ec, test[0]).toString(), test[0]);
    }

    /**
     * Values that throw an error if they are read.
     */
    @Test
    void unreadable_values_raise_an_error() {
        final String init = """
                <script>
                  var getter = {enumerable: true, get: function() { throw new Error('failed'); }};
                  n = [{o: Object.defineProperty(o, 'k', getter)}];
                  Object.defineProperty(a, 0, getter);
                </script>""";
        for (String value : new String[]{"a", "o", "n"}) {
            for (String content : new String[]{
                    "<log expr='$'/>", "<send event='x'><param name='p' expr='$'/></send>",
                    "<send event='x' namelist='$'/>", "<send event='x'><content expr='$'/></send>"}) {
                // The script is executed without error, even if the result is not readable.
                assert_content("<data id='a' expr='[1]'/><data id='o' expr='{k:1}'/><data id='n'/>",
                        ("<onentry>" + init + "<script>$</script><raise event='e'/></onentry>"
                                + "<transition event='e' target='s1'/></state><state id='s1'><onentry>" + content + "</onentry>"
                                + "<transition event='error.execution' target='pass'/>").replace("$", value));
            }
        }
    }

    /**
     * W3C: Content is JSON or a space-normalized string.
     */
    @Test
    void text_of_content_is_converted() {
        final String[][] tests = {
                {"{ \"productName\" : \"bar\", \"size\" : 27 }",
                        "_event.data.productName === \"bar\" &amp;&amp; _event.data.size === 27"},
                {"[1, \"a  b\", true, null, {\"k\":-1.5}]",
                        "JSON.stringify(_event.data) === \"[1,\\\"a  b\\\",true,null,{\\\"k\\\":-1.5}]\""},
                {"[9007199254740993]", "typeof _event.data[0] === \"number\""},
                {"\"a  b\"", "_event.data === \"a  b\""},
                {"true", "_event.data === true"},
                {"123", "_event.data === 123"},
                {"\nthis is  a \t\n string\n", "_event.data === \"this is a string\""},
                // No JSON, must not be executed.
                {"main", "_event.data === \"main\""},
                {"x = 5", "_event.data === \"x = 5\" &amp;&amp; x === 1"},
                {"{k:  1}", "_event.data === \"{k: 1}\""},
                {"a\u00a0 b", "_event.data === \"a\u00a0 b\""},
                // XML is not supported and not modified.
                {"<a>b  c</a>", "_event.data === \"&lt;a>b  c&lt;/a>\""},
        };
        for (String[] test : tests) {
            for (String target : new String[]{"", " target='#_internal'", " type='scxml'"})
                assert_content("<data id='x' expr='1'/>",
                        "<onentry><send event='e'" + target + "><content>" + test[0] + "</content></send></onentry>"
                                + "<transition event='e' cond='" + test[1] + "' target='pass'/>");
            assert_content("<data id='x' expr='1'/>",
                    "<initial><transition target='s1'/></initial>"
                            + "<final id='s1'><donedata><content>" + test[0] + "</content></donedata></final>"
                            + "<transition event='done.state.main' cond='" + test[1] + "' target='pass'/>");
        }
        // The result of an expression is already a value.
        for (String value : new String[]{"\"a  b\"", "\"123\"", "\"{}\"", "\" true \""})
            assert_content("", "<onentry><send event='e'><content expr='" + value + "'/></send></onentry>"
                    + "<transition event='e' cond='_event.data === " + value + "' target='pass'/>");
        for (String content : new String[]{
                "<onentry><send event='e'><param name='p' expr='{k:1}'/></send></onentry>"
                        + "<transition event='e' cond='_event.data.p.k === 1' target='pass'/>",
                "<onentry><send event='e'><content expr='{k:1}'/></send></onentry>"
                        + "<transition event='e' cond='_event.data.k === 1' target='pass'/>",
                "<onentry><log expr='{k:1, l:2}'/><raise event='e'/></onentry><transition event='e' target='pass'/>"})
            assert_content("", content);
    }

    /**
     * Values passed by "namelist" or "param" replace the initial values of the invoked session.
     */
    @Test
    void values_are_passed_to_invoked_session() {
        assert_passes("""
                <scxml initial='main' datamodel='ecmascript'>
                      <datamodel><data id='n' expr='1'/><data id='s' expr='"text"'/></datamodel>
                      <state id='main'>
                        <invoke type='scxml' namelist='n s'>
                          <param name='b' expr='true'/>
                          <param name='j' expr='"[1]"'/>
                          <param name='z' expr='null'/>
                          <param name='a' expr='[2,3]'/>
                          <param name='o' expr='({k:1})'/>
                          <content>
                            <scxml initial='check' datamodel='ecmascript'>
                              <datamodel>
                                <data id='n' expr='0'/><data id='s'/><data id='b' expr='false'/>
                                <data id='z' expr='0'/><data id='a'/><data id='o'/>
                                <data id='unchanged' expr='5'/><data id='j'>text</data>
                              </datamodel>
                              <state id='check'>
                                <transition target='end' cond='[n === 1, s === "text", b === true,
                                     z === null, a[1] === 3, o.k === 1, unchanged === 5,
                                     j === "[1]"].every(Boolean)'>
                                  <send target='#_parent' event='success'>
                                    <param name='o' expr='o'/>
                                  </send>
                                </transition>
                                <transition target='end'>
                                  <send target='#_parent' event='failure'/>
                                </transition>
                              </state>
                              <final id='end'/>
                            </scxml>
                          </content>
                        </invoke>
                        <transition event='success' cond='_event.data.o.k === 1' target='pass'/>
                        <transition event='*' target='fail'/>
                      </state>
                      <final id='pass'/>
                      <final id='fail'/>
                    </scxml>""");
    }

    @Test
    void in_function() {
        assert_passes("""
                <scxml initial='Main' datamodel='ecmascript'>
                      <state id='Main'>
                        <onentry>
                           <if cond='In("Main")'>
                              <raise event='MainIsIn'/>
                           </if>
                        </onentry>
                        <transition event="MainIsIn" target="pass_1"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <state id='pass_1'>
                        <onentry>
                           <if cond='In("Main")'>
                              <log expr='"Still in main?"'/>
                           <elseif cond='!In("Main")'/>
                              <raise event='MainIsNotIn'/>
                           </if>
                        </onentry>
                        <transition event="MainIsNotIn" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                      <final id='pass'>
                        <onentry>
                          <log label='Outcome' expr='"pass"'/>
                        </onentry>
                      </final>
                      <final id="fail">
                        <onentry>
                          <log label="Outcome" expr="'fail'"/>
                        </onentry>
                      </final>
                    </scxml>""");
    }
}
