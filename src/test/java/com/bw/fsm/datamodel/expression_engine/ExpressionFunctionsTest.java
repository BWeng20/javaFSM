package com.bw.fsm.datamodel.expression_engine;

import com.bw.fsm.Data;
import com.bw.fsm.Event;
import com.bw.fsm.Fsm;
import com.bw.fsm.ParamPair;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionException;
import com.bw.fsm.tracer.DefaultTracer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.bw.fsm.FsmTestTool.source;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the internal functions of the expression language.
 */
class ExpressionFunctionsTest {

    private static RFsmExpressionDatamodel create_datamodel() {
        var ec = new RFsmExpressionDatamodel(new GlobalData(new DefaultTracer()));
        ec.add_functions(new Fsm());
        final Event event = Event.new_simple("e");
        event.param_values = List.of(
                new ParamPair("count", new Data.String("5")),
                new ParamPair("json", new Data.String("{\"k\":[1,{\"l\":\"x\"}]}")));
        ec.set_event(event);
        assertFalse(ec.execute(source("n ?= null; m ?= {'b':2,'a':1,'c':null}; list ?= [3,1.5,'x',[1,2]]")) instanceof Data.Error);
        return ec;
    }

    /**
     * Each condition has to be true.
     */
    private static void assert_all(String... conditions) {
        final var ec = create_datamodel();
        for (String condition : conditions)
            assertTrue(assertDoesNotThrow(() -> ec.execute_condition(source(condition)), condition), condition);
    }

    /**
     * The expression has to fail with a message that contains the text.
     */
    private static void assert_error(String expression, String expected) {
        final Data result = create_datamodel().execute(source(expression));
        assertInstanceOf(Data.Error.class, result, expression);
        assertTrue(result.toString().contains(expected), () -> "'" + expression + "' results in '" + result + "'");
    }

    @Test
    void default_replaces_missing_values() {
        assert_all(
                "default(unknown, 5) == 5",
                "unknown.default(5) == 5",
                "default(m.unknown, 5) == 5",
                "default(m.unknown.k, 5) == 5",
                "default(list[9], 5) == 5",
                "default(_event.data.unknown, 5) == 5",
                "default(_event.sendid, 'none') == 'none'",
                "default(n, 0) + 1 == 1",
                "default(m.c, 0) == 0",
                "default(toNumber('x'), -1) == -1",
                "default(unknown, default(m.unknown, 7)) == 7",
                // Existing values are never replaced.
                "default(m.b, 5) == 2",
                "default(false, true) == false",
                "default(0, 5) == 0",
                "default('', 'x') == ''",
                "default([], 5) == []",
                "default(m.b, unknown) == 2",
                // Nothing is created.
                "!isDefined(unknown) & !isDefined(m.unknown) & length(m) == 3");
        final String[][] errors = {
                {"default(unknown, other)", "=> Variable 'other' not found"},
                {"default(unknown)", "Wrong number of arguments for 'default'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void keys_are_sorted() {
        assert_all(
                "keys(m) == ['a','b','c']",
                "m.keys().length() == 3",
                "m[keys(m)[1]] == 2",
                "keys({}) == []");
        final String[][] errors = {
                {"keys(list)", "Wrong argument type for 'keys'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void contains_searches_in_text_arrays_and_maps() {
        assert_all(
                "contains('abc', 'bc')",
                "'abc'.contains('')",
                "!contains('abc', 'cb')",
                "list.contains('x')",
                "contains(list, 3.0)",
                "contains(list, [1,2])",
                "!contains(list, '3')",
                "!contains([], null)",
                "contains(list, list) == false",
                "contains(m, 'a')",
                "contains(m, 'c')",
                "!contains(m, 1)",
                "contains({5:'x'}, 5)");
        final String[][] errors = {
                {"contains('a5', 5)", "Wrong argument type for 'contains'"},
                {"contains(5, 5)", "Wrong argument type for 'contains'"},
                {"contains(list, unknown)", "=> Variable 'unknown' not found"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void substring_and_split_work() {
        assert_all(
                "substring('abcdef', 2) == 'cdef'",
                "'abcdef'.substring(1, 3) == 'bc'",
                "substring('\u00e4\u00f6\ud83d\ude00x', 1, 3) == '\u00f6\ud83d\ude00'",
                "substring('abc', 1, 99) == 'bc'",
                "substring('abc', 3) == ''",
                "substring('abc', 99) == ''",
                "substring('abc', 2, 1) == ''",
                "split('a,b,,c', ',') == ['a','b','','c']",
                "'k=v'.split('=')[1] == 'v'",
                "split('abc', ',') == ['abc']",
                "split('', ',') == ['']",
                "split('a\u00f6', '') == ['a','\u00f6']",
                "split('', '') == []");
        final String[][] errors = {
                {"substring('abc', -1)", "Illegal position -1 for 'substring'"},
                {"substring('abc', 'abc'.indexOf('x'))", "Illegal position -1"},
                {"substring('abc', 1.5)", "Wrong argument type for 'substring'"},
                {"substring(123, 1)", "Wrong argument type for 'substring'"},
                {"substring('abc')", "Wrong number of arguments"},
                {"split('abc', 1)", "Wrong argument type for 'split'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void numbers_are_rounded() {
        assert_all(
                "round(2.5) == 3 & round(2.4) == 2 & round(-2.5) == -3",
                "floor(2.9) == 2 & floor(-2.1) == -3 & floor(4) == 4",
                // The result is an integer.
                "toString(round(2.0)) == '2'",
                "[1,2,3][floor(7 / 4)] == 2",
                "round(9223372036854775807) == 9223372036854775807",
                "round(1e300) == 1e300 & floor(-1e300) == -1e300");
        final String[][] errors = {
                {"round('2.5')", "Wrong argument type for 'round'"},
                {"floor(null)", "Wrong argument type for 'floor'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void min_and_max_select_a_number() {
        assert_all(
                "min(3, 1, 2) == 1 & max(3, 1, 2) == 3",
                "min(1.5, 2) == 1.5 & max(1.5, 2) == 2",
                "max(-1, -2.5) == -1 & min(5) == 5",
                "[4, 9, 2].min() == 2 & max([4, 9, 2]) == 9",
                "max(9223372036854775806, 9223372036854775807) == 9223372036854775807",
                "min(9223372036854775807, 9223372036854775806) == 9223372036854775806");
        final String[][] errors = {
                {"max('a', 'b')", "Wrong argument type for 'max'"},
                {"min(1, null)", "Wrong argument type for 'min'"},
                {"min(1, [2])", "Wrong argument type for 'min'"},
                {"max([])", "At least one number is needed for 'max'"},
                {"max()", "Wrong number of arguments for 'max'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void to_number_converts_text() {
        assert_all(
                "toNumber('5') * 2 == 10",
                "toNumber(_event.data.count) + 1 == 6",
                "_event.data.count.toNumber() == 5",
                "toNumber(' -12 ') == -12",
                "toNumber('+3') == 3",
                "toNumber('2.50') == 2.5",
                "toNumber('1e3') == 1000",
                "toNumber(7) == 7",
                "toNumber(7.5) == 7.5",
                "toString(toNumber('9223372036854775807')) == '9223372036854775807'");
        final String[] illegal = {
                "",
                " ",
                "abc",
                "5 6",
                "1,5",
                "0x10",
                "inf",
                "NaN",
                "infinity",
                "1e999",
        };
        for (String text : illegal)
            assert_error("toNumber('" + text + "')", "'" + text + "' is not a legal number for 'toNumber'");
        final String[][] errors = {
                {"toNumber(null)", "Wrong argument type for 'toNumber'"},
                {"toNumber(true)", "Wrong argument type for 'toNumber'"},
                {"toNumber([1])", "Wrong argument type for 'toNumber'"},
                {"toNumber(unknown)", "=> Variable 'unknown' not found"},
                {"toNumber()", "Wrong number of arguments for 'toNumber'"},
        };
        for (String[] error : errors)
            assert_error(error[0], error[1]);
    }

    @Test
    void parse_json_creates_data() {
        assert_all(
                "parseJson(_event.data.json).k[1].l == 'x'",
                "parseJson(_event.data.json) == {'k':[1,{'l':'x'}]}",
                "parseJson('[1, 2.5, true, null]') == [1, 2.5, true, null]",
                "parseJson(' 5 ') + 1 == 6",
                "parseJson('\"\\u00e4\"') == '\\u00e4'",
                "parseJson('9223372036854775807') - 1 == 9223372036854775806",
                "parseJson('-9223372036854775808') + 1 == -9223372036854775807");
        // Received text must never be executed.
        final String[] illegal = {
                "",
                "abc",
                "1 + 1",
                "m",
                "[1",
                "{k:1}",
                "[length(list)]",
                "1; 2",
        };
        for (String text : illegal)
            assert_error("parseJson('" + text + "')", "Illegal JSON (");
        assert_error("parseJson('" + "[".repeat(100_000) + "')", "Illegal JSON (");
        assert_error("parseJson(5)", "Wrong argument type for 'parseJson'");
        assert_error("parseJson(null)", "Wrong argument type for 'parseJson'");
    }
}
