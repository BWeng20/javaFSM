package com.bw.fsm.datamodel.expression_engine;

import com.bw.fsm.CommonContent;
import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.Fsm;
import com.bw.fsm.ParamPair;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.datamodel.SourceCode;
import com.bw.fsm.executableContent.Parameter;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.tracer.DefaultTracer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.bw.fsm.FsmTestTool.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests how values are copied, protected and reported by the expression datamodel.
 */
class ExpressionValuesTest {

    private static RFsmExpressionDatamodel new_datamodel() {
        var ec = new RFsmExpressionDatamodel(new GlobalData(new DefaultTracer()));
        ec.add_functions(new Fsm());
        return ec;
    }

    /**
     * Creates a datamodel with system variables and the event data "{'m': {'k': 1}, 'list': [1,2]}".
     */
    private static RFsmExpressionDatamodel create_datamodel_with_event() {
        var ec = new_datamodel();
        ec.initialize_read_only("_sessionid", new Data.Integer(1));
        final Event event = Event.new_simple("e");
        event.param_values = List.of(
                new ParamPair("m", source("{'k':1}")),
                new ParamPair("list", source("[1,2]")));
        ec.set_event(event);
        return ec;
    }

    /**
     * Creates a datamodel with "a = {'k': 1, 'm': {'k': 1}, 'list': [1,2]}".
     */
    private static RFsmExpressionDatamodel create_datamodel_with_map() {
        var ec = new_datamodel();
        execute_all(ec, "a ?= {'k':1, 'm':{'k':1}, 'list':[1,2]}");
        return ec;
    }

    private static Data execute_all(RFsmExpressionDatamodel ec, String script) {
        final Data result = ec.execute(source(script));
        assertFalse(result instanceof Data.Error, () -> "'" + script + "' results in " + result);
        return result;
    }

    private static void assert_conditions(RFsmExpressionDatamodel ec, String hint, String... conditions) {
        for (String condition : conditions)
            assertTrue(assertDoesNotThrow(() -> ec.execute_condition(source(condition)), () -> condition + " after " + hint),
                    () -> condition + " after " + hint);
    }

    private static final String A_IS_UNCHANGED = "a == {'k':1, 'm':{'k':1}, 'list':[1,2]}";

    private static void assert_system_variables_unchanged(RFsmExpressionDatamodel ec, String hint) {
        assert_conditions(ec, hint, "_sessionid == 1", "_event.name == 'e'", "length(_event) == 7",
                "length(_event.data) == 2", "_event.data.m == {'k':1}", "_event.data.list == [1,2]");
    }

    private static void assert_error(RFsmExpressionDatamodel ec, String expression, String expected) {
        final Data result = ec.execute(source(expression));
        assertInstanceOf(Data.Error.class, result, expression);
        assertTrue(result.toString().contains(expected), () -> expression + " results in " + result);
    }

    private static void assert_single_error(RFsmExpressionDatamodel ec, String hint) {
        assertFalse(ec.global_data.internalQueue.isEmpty(), hint);
        assertEquals("error.execution", ec.global_data.internalQueue.dequeue().name, hint);
        assertTrue(ec.global_data.internalQueue.isEmpty(), hint);
    }

    @Test
    void functions_work() {
        final var ec = new_datamodel();
        assert_conditions(ec, "", "indexOf('abc', 'bc') == 1", "'abc'.indexOf('bc') == 1",
                "'abc'.length() == 3", "{'a':1,'b':5}.length() == 2",
                "abs(-102.111) == 102.111", "abs(-124) == 124",
                "toString(-102) == '-102'", "[1,2,'abc',[1.2]].toString() == '1,2,abc,1.2'",
                "'abcdef'.toString() == 'abcdef'");
        final String[] conditions = {
                "length('\u00e4\u00f6') == 2",
                "'\u20acuro'.length() == 4",
                "length('\ud83d\ude00') == 1",
                "length('') == 0",
                "indexOf('\u00e4b', 'b') == 1",
                "'a\u00f6\u20acc'.indexOf('\u20acc') == 2",
                "indexOf('\u00e4b', '\u00e4') == 0",
                "indexOf('\u00e4b', 'x') == -1",
        };
        assert_conditions(ec, "", conditions);
        assert_error(ec, "abs(-9223372036854775808)", "Integer overflow in 'abs'");
    }

    @Test
    void illegal_event_content_raises_error() {
        final var ec = new_datamodel();
        final Event event = Event.new_simple("x");
        event.content = source("nope");
        ec.set_event(event);
        assert_single_error(ec, "nope");
        assert_conditions(ec, "nope", "_event.data == null");
    }

    @Test
    void custom_actions_replace_internal_functions() {
        final var ec = create_datamodel_with_event();
        final var actions = new ActionWrapper();
        for (String name : new String[]{"myAction", "length"})
            actions.add_action(name, (arguments, global) -> new Data.String("custom"));
        ec.global_data.actions = actions;
        assert_conditions(ec, "", "myAction() == 'custom'", "length('a') == 'custom'", "abs(-1) == 1",
                "In('unknown') == false");
        assert_error(ec, "unknownAction()", "");
    }

    @Test
    void conditions_reject_assignments() {
        final var ec = create_datamodel_with_event();
        execute_all(ec, "a ?= 5");
        final String[] conditions = {
                "a = 1",
                "a ?= 1",
                "b ?= 1",
                "a == 5 & (a = 1)",
                "a == 1 & (a = 1)",
                "length([a = 1]) == 1",
                "a = 1; true",
        };
        for (String condition : conditions) {
            for (int source_id : new int[]{0, 4711}) {
                // The second time the source could be in the cache.
                for (int i = 0; i < 2; ++i) {
                    final var e = assertThrows(ExpressionException.class,
                            () -> ec.execute_condition(new Data.Source(new SourceCode(condition, source_id))), condition);
                    assertTrue(e.getMessage().contains("Illegal assignment in condition"), e.getMessage());
                }
            }
        }
        assert_conditions(ec, "", "a == 5", "!isDefined(b)", "a <= 5 & a >= 5 & a != 4");
        // Outside of conditions nothing changes.
        execute_all(ec, "a = 1; b ?= (a = 2)");
    }

    @Test
    void syntax_errors_contain_source_and_reason() {
        final var ec = create_datamodel_with_event();
        final String expected = "Script Error: a b => Operator expected before 'b' at column 3";
        assertEquals(expected, ec.execute(source("a b")).toString());
        assertEquals(expected, ec.execute_expression(source("a b")).toString());
        assertEquals(expected, assertThrows(ExpressionException.class, () -> ec.execute_condition(source("a b"))).getMessage());
    }

    @Test
    void integer_overflow_is_an_error() {
        final var ec = create_datamodel_with_event();
        execute_all(ec, "max ?= 9223372036854775807; min ?= -9223372036854775808");
        final String[][] errors = {
                {"max + 1", "+"},
                {"min + -1", "+"},
                {"min - 1", "-"},
                {"0 - min", "-"},
                {"-min", "-"},
                {"max * 2", "*"},
                {"min * -1", "*"},
                {"min.abs()", "abs"},
        };
        for (String[] error : errors)
            assert_error(ec, error[0], "Integer overflow in '" + error[1] + "'");
        final String[] conditions = {
                "max - 1 + 1 == max",
                "min + 1 - 1 == min",
                "-max - 1 == min",
                "max * -1 == min + 1",
                "min % -1 == 0",
                "abs(min + 1) == max",
                // Doubles have a larger range.
                "max * 2.0 > 1.8e19",
                "max + 1.0 > 9.2e18",
        };
        assert_conditions(ec, "", conditions);
        // Integers are not exactly convertible to doubles.
        assert_conditions(ec, "", "9007199254740993 != 9007199254740992", "-9223372036854775808");
        assertFalse(assertDoesNotThrow(() -> ec.execute_condition(source("0"))));
    }

    /**
     * A failed operand must not be compared like a value.
     */
    @Test
    void errors_of_operands_are_reported() {
        final var ec = create_datamodel_with_event();
        final String[] expressions = {
                "9223372036854775807 + 1 == 5",
                "9223372036854775807 + 1 != 5",
                "5 != 9223372036854775807 * 2",
                "true + false == false",
                "5 / 0 == 1",
                "1 != 5 % 0",
                "'a' * 2 == null + 1",
                "!('a' < 1 == true)",
                "5 / 0 == 1 | true",
                "true & 5 / 0 != 1",
                "[5 / 0 == 1]",
                "result ?= 5 / 0",
        };
        for (String expression : expressions) {
            assert_error(ec, expression, "");
            assertThrows(ExpressionException.class, () -> ec.execute_condition(source(expression)), expression);
        }
        final String[] conditions = {
                "!isDefined(result)",
                "true | 5 / 0 == 1",
                "(false & 5 / 0 == 1) == false",
                "!isDefined(5 / 0 == 1)",
                "default(5 / 0 != 1, 'x') == 'x'",
        };
        assert_conditions(ec, "", conditions);
    }

    @Test
    void booleans_can_not_be_added() {
        final var ec = create_datamodel_with_event();
        for (String expression : new String[]{"true + false", "true + true", "true + 1", "1 + false"})
            assert_error(ec, expression, "Wrong argument types for '+'");
        assert_conditions(ec, "", "'is ' + true == 'is true'", "[1] + true == [1,true]", "null + 'a' == 'nulla'");
    }

    @Test
    void errors_in_arrays_and_maps_are_reported() {
        final var ec = create_datamodel_with_event();
        final String[] scripts = {
                "[null + 1]",
                "[1, '5' * 2]",
                "[[1, [null + 1]]]",
                "{'k': null + 1}",
                "{(null + 1): 1}",
                "[{'k': [null + 1]}]",
                "x ?= [null + 1]",
                "[null + 1].length()",
        };
        for (String script : scripts)
            assert_error(ec, script, "");
        assert_conditions(ec, "", "!isDefined(x)", "!isDefined([null + 1])");
    }

    @Test
    void system_variables_are_read_only() {
        final var ec = create_datamodel_with_event();
        // There is no session that handles the errors.
        ec.global_data.error_limit = 0;
        final String[] locations = {
                "_sessionid",
                "_event",
                "_event.name",
                "_event['name']",
                "_event.data",
                "_event.data.m",
                "_event.data.m.k",
                "_event['data'].m['k']",
                "_event.data.list[0]",
                "[_event.data.m][0].k",
                "{'m':_event.data.m}.m.k",
                // Not existing members must not be created.
                "_event.unknown",
                "_event['unknown']",
                "_event.data.m.unknown",
        };
        for (String location : locations) {
            for (String operator : new String[]{"=", "?="}) {
                assert_error(ec, location + " " + operator + " 5", "");
                assert_system_variables_unchanged(ec, location + operator);
            }
            // <assign>
            assertFalse(ec.assign(source(location), source("5")), location);
            assert_system_variables_unchanged(ec, location);
            assert_single_error(ec, location);
        }
    }

    /**
     * "null" is no value, so it is neither less nor greater than a number.
     */
    @Test
    void null_is_not_a_number() {
        final var ec = new_datamodel();
        // <data id="count"/>
        ec.set_from_state_data(Map.of("count", source("")), true);
        final String[][] operands = {
                {"null", "1"},
                {"1", "null"},
                {"null", "2.5"},
                {"null", "null"},
                {"count", "5"},
                {"5", "count"},
        };
        for (String operator : new String[]{"<", "<=", ">", ">=", "+", "-", "*", "/", "%"}) {
            final String message = "+-*/%".contains(operator)
                    ? "Wrong argument types for '" + operator + "'" : "'" + operator + "' supports only";
            for (String[] operand : operands) {
                final String script = operand[0] + " " + operator + " " + operand[1];
                assert_error(ec, script, message);
                assertThrows(ExpressionException.class, () -> ec.execute_condition(source(script)), script);
            }
        }
        final String[] conditions = {
                "null == null",
                "count == null",
                "null != 0",
                "count != 0",
                "!(null == 0)",
                "[null] != [0]",
                "default(count, 0) < 5",
                "count == null or count < 5",
                "!(count != null and count < 5)",
        };
        assert_conditions(ec, "", conditions);
    }

    /**
     * Parsed expressions are shared, but the values are always copied.
     */
    @Test
    void shared_expressions_have_independent_values() {
        final var ec = new_datamodel();
        final Data script = new Data.Source(new SourceCode("a ?= [1, {'k':'x'}]; a[0] = a[0] + 5; a[1].k = a[1].k + 'y'; a", 1));
        final Data reset = new Data.Source(new SourceCode("a = 0", 2));
        for (int i = 0; i < 3; ++i) {
            final Data result = ec.execute(script);
            assertEquals("[6,{'k':xy}]", result.toString());
            // The result doesn't belong to the variable or the expression.
            ((Data.Array) result).values.clear();
            assert_conditions(ec, "", "a[0] == 6");
            ec.execute(reset);
        }

        // <assign location="b" expr="a"/>
        ec.execute(script);
        execute_all(ec, "b ?= 0");
        final Data location = new Data.Source(new SourceCode("b", 3));
        final Data expression = new Data.Source(new SourceCode("a", 4));
        final Data modify = new Data.Source(new SourceCode("b[1].k = 5", 5));
        for (int i = 0; i < 3; ++i) {
            assertTrue(ec.assign(location, expression));
            assert_conditions(ec, "", "b == a");
            ec.execute(modify);
            assert_conditions(ec, "", "b[1].k == 5 and a[1].k == 'xy'");
        }
    }

    /**
     * W3C 5.10: _event must not be bound until the first event is processed.
     */
    @Test
    void event_is_reserved_before_the_first_event() {
        final String[][] tests = {
                {"isDefined(_event)", "false"},
                {"isDefined(_event.name)", "false"},
                {"default(_event, 1)", "1"},
                // Reading
                {"_event", null},
                {"_event.name", null},
                {"_event == null", null},
                {"_event + 'x'", null},
                {"[_event]", null},
                {"a ?= _event", null},
                // Writing
                {"_event = 5", null},
                {"_event ?= 5", null},
                {"_event.name = 5", null},
                {"_event.name ?= 5", null},
        };
        for (String[] test : tests) {
            final var ec = new_datamodel();
            final Data result = ec.execute(source(test[0]));
            assertEquals(test[1], result instanceof Data.Error ? null : result.toString(), test[0]);
            assert_conditions(ec, test[0], "!(isDefined(_event) or isDefined(a))");
            ec.set_event(Event.new_simple("first"));
            assert_conditions(ec, test[0], "_event.name == 'first'");
        }
    }

    @Test
    void copies_of_system_variables_are_independent() {
        final var ec = create_datamodel_with_event();
        // Results of operators are temporary data.
        execute_all(ec, "([] + _event.data.list)[0] = 5");
        assert_system_variables_unchanged(ec, "operator");
        final String[][] tests = {
                {"a ?= _event.data; a.m.k = 5; a.x ?= 6", "a.m.k + a.x == 11"},
                {"b ?= 0; b = _event; b.name = 'x'", "b.name == 'x'"},
                {"c ?= [_sessionid]; c[0] = 5", "c == [5]"},
                {"d ?= [_event.data.m]; d[0].k = 5", "d[0].k == 5"},
                {"e ?= {'m':_event.data.m}; e.m.k = 5", "e.m.k == 5"},
                {"f ?= [] + _event.data.list; f[0] = 5", "f == [5,2]"},
        };
        for (String[] test : tests) {
            execute_all(ec, test[0]);
            assert_conditions(ec, test[0], test[1]);
            assert_system_variables_unchanged(ec, test[0]);
        }

        // <data id="id" expr="_sessionid"/><data id="list" expr="_event.data.list"/>
        ec.set_from_state_data(Map.of("id", source("_sessionid"), "list", source("_event.data.list")), true);
        for (String script : new String[]{"id = 5", "list[0] = 5"}) {
            execute_all(ec, script);
            assert_system_variables_unchanged(ec, script);
        }

        // <foreach array="_event.data.list" item="item">
        final int[] count = {0};
        assertTrue(ec.execute_for_each(source("_event.data.list"), "item", "", () -> {
            ++count[0];
            execute_all(ec, "item = 5");
            return true;
        }));
        assertEquals(2, count[0]);
        assert_system_variables_unchanged(ec, "foreach");
    }

    @Test
    void assignments_copy_completely() {
        final Object[][] tests = {
                {"b ?= a; b.k = 5; b.m.k = 5; b.list[0] = 5; b.x ?= 5",
                        new String[]{"b == {'k':5, 'm':{'k':5}, 'list':[5,2], 'x':5}"}},
                {"b ?= 0; b = a; b.m.k = 5", new String[]{"b.m.k == 5"}},
                {"b ?= a.m; b.k = 5", new String[]{"b.k == 5"}},
                {"b ?= a.list; b[1] = 5", new String[]{"b == [1,5]"}},
                // Chained assignment
                {"b ?= 0; c ?= 0; b = c = a; b.m.k = 5", new String[]{"b.m.k == 5", "c.m.k == 1"}},
                // Members of arrays and maps, also if used more than once
                {"b ?= [a, a]; b[0].k = 5", new String[]{"b[0].k == 5", "b[1].k == 1"}},
                {"b ?= {'x':a, 'y':a}; b.x.m.k = 5", new String[]{"b.x.m.k == 5", "b.y.m.k == 1"}},
                {"b ?= [] + a.list; b[0] = 5", new String[]{"b == [5,2]"}},
                {"b ?= [0]; b[0] = a; b[0].m.k = 5", new String[]{"b[0].m.k == 5"}},
        };
        for (Object[] test : tests) {
            final var ec = create_datamodel_with_map();
            execute_all(ec, (String) test[0]);
            assert_conditions(ec, (String) test[0], (String[]) test[1]);
            assert_conditions(ec, (String) test[0], A_IS_UNCHANGED);
        }

        // Modification of the original
        var ec = create_datamodel_with_map();
        execute_all(ec, "b ?= a; a.k = 5; a.m.k = 5; a.list[0] = 5");
        assert_conditions(ec, "original", "b == {'k':1, 'm':{'k':1}, 'list':[1,2]}", "a.m.k == 5");

        // A copy of itself
        execute_all(ec, "c ?= {'k':1}; c.me ?= c; c.me.k = 5");
        assert_conditions(ec, "itself", "c == {'k':1, 'me':{'k':5}}");

        // <assign>
        ec = create_datamodel_with_map();
        execute_all(ec, "b ?= 0");
        assertTrue(ec.assign(source("b"), source("a")));
        execute_all(ec, "b.m.k = 5");
        assert_conditions(ec, "assign", "b.m.k == 5", A_IS_UNCHANGED);
    }

    @Test
    void data_elements_are_initialized_with_a_copy() {
        final var ec = create_datamodel_with_map();
        ec.set_from_state_data(Map.of("b", source("a"), "c", source("a.m"), "d", source("a.k")), true);
        for (String script : new String[]{"c.k = 5", "d = 5", "b.m.k = 5", "b = 5"}) {
            execute_all(ec, script);
            assert_conditions(ec, script, A_IS_UNCHANGED);
        }
        assert_conditions(ec, "data", "b == 5", "c.k == 5", "d == 5");
    }

    @Test
    void foreach_works_on_a_copy() {
        final String[][] tests = {
                {"a.list", "item = 5"},
                {"[a, a]", "item.k = item.k + 1; ok = ok & item.k == 2"},
                // Modification of the collection must not affect the iteration.
                {"a.list", "ok = ok & item < 3; list[0] = 5; list[1] = 5"},
                {"list", "ok = ok & item < 3; list[0] = 5; list[1] = 5"},
        };
        for (String[] test : tests) {
            final var ec = create_datamodel_with_map();
            execute_all(ec, "ok ?= true; list ?= a.list");
            final int[] count = {0};
            assertTrue(ec.execute_for_each(source(test[0]), "item", "", () -> {
                ++count[0];
                execute_all(ec, test[1]);
                return true;
            }));
            assertEquals(2, count[0]);
            assert_conditions(ec, test[1], "ok", A_IS_UNCHANGED);
        }
    }

    /**
     * W3C: The arguments must be evaluated when the send element is evaluated, and not when the
     * message is actually dispatched.
     */
    @Test
    void values_of_events_are_copied() {
        final var ec = create_datamodel_with_map();
        final Data expected = execute_all(ec, "{'k':1, 'm':{'k':1}, 'list':[1,2]}");

        final List<ParamPair> values = new ArrayList<>();
        final Parameter expr = new Parameter();
        expr.name = "expr";
        expr.expr = "a";
        final Parameter location = new Parameter();
        location.name = "location";
        location.location = "a";
        ec.evaluate_params(List.of(expr, location), values);
        final Data content = ec.evaluate_content(new CommonContent(null, "a"));
        final Data from_name_list = ec.get_by_location("a");

        execute_all(ec, "a.k = 5; a.m.k = 5; a.list[0] = 5");
        assertEquals(2, values.size());
        for (ParamPair value : values)
            assertEquals(expected, value.value, value.name);
        assertEquals(expected, content);
        assertEquals(expected, from_name_list);
    }

    /**
     * The event data of an event without data must stay empty for all following events.
     */
    @Test
    void empty_event_data_stays_empty() {
        final var ec = create_datamodel_with_event();
        for (String script : new String[]{"_event.data = 5", "x ?= [_event.data]; x[0] = 5"}) {
            ec.set_event(Event.new_simple("empty"));
            ec.execute(source(script));
            ec.set_event(Event.new_simple("empty"));
            assertEquals(Data.Null.NULL, ec.execute(source("_event.data")), script);
        }
    }

    /**
     * Each session has its own states.
     */
    @Test
    void in_works_after_a_session_was_invoked() {
        assert_passes("""
                <scxml initial='a' datamodel='rfsm-expression'>
                      <state id='a'>
                        <invoke type='scxml'><content>
                          <scxml initial='x' datamodel='rfsm-expression'>
                            <state id='x'>
                              <transition cond="In('x') and not In('a')" target='y'/>
                            </state>
                            <state id='y'>
                              <onentry><send event='ready' target='#_parent'/></onentry>
                            </state>
                          </scxml>
                        </content></invoke>
                        <transition event='ready' cond="In('a') and not In('y')" target='pass'/>
                        <transition event='ready' target='fail'/>
                      </state>
                      <final id='pass'/><final id='fail'/>
                    </scxml>""");
    }
}
