package com.bw.fsm.expressionEngine;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.datamodel.expression_engine.RFsmExpressionDatamodel;
import com.bw.fsm.expressionEngine.expression.Index;
import com.bw.fsm.tracer.DefaultTracer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

class ExpressionParserTest {

    private static GlobalData create_global_data() {
        return new GlobalData(new DefaultTracer());
    }

    private static Data execute_all(String... statements) throws ExpressionException {
        final GlobalData context = create_global_data();
        Data result = null;
        for (String statement : statements)
            result = ExpressionParser.execute(statement, context);
        return result;
    }

    /**
     * Executes the statements in the same context and checks the result of the last one.
     */
    private static void assert_result(Data expected, String... statements) {
        assertEquals(expected, assertDoesNotThrow(() -> execute_all(statements), () -> Arrays.toString(statements)),
                () -> Arrays.toString(statements));
    }

    private static void assert_result(long expected, String... statements) {
        assert_result(new Data.Integer(expected), statements);
    }

    private static void assert_result(double expected, String... statements) {
        assert_result(new Data.Double(expected), statements);
    }

    private static void assert_result(boolean expected, String... statements) {
        assert_result(Data.Boolean.fromBoolean(expected), statements);
    }

    /**
     * The expression has to fail or to result in an error.
     */
    private static void assert_error(String expected_message, String expression, GlobalData context) {
        String message;
        try {
            final Data result = ExpressionParser.execute(expression, context);
            assertInstanceOf(Data.Error.class, result, expression);
            message = result.toString();
        } catch (ExpressionException e) {
            message = e.getMessage();
        }
        assertTrue(message.contains(expected_message), expression + ": " + message);
    }

    @Test
    void simple_expressions() {
        assert_result(12 * 3.4, "12 * 3.4");
        assert_result(24, "(12 * 2)");
        assert_result(26, "(1 * 2) + (12 * 2)");
        assert_result(20, "12 + 2 * 4");
        assert_result(56, "(12 + 2) * 4");
        assert_result(12, "X?=2;A?=X*6");
        assert_result(9, "1+1;2+2;3*3");
        assert_result(new Data.String("hello"), "A ?= {'b':{'c':'hello'}}", "A.b.c");
        assertDoesNotThrow(() -> ExpressionParser.parse("method(1,2,3,4)"));
        assertInstanceOf(Index.class, assertDoesNotThrow(() -> ExpressionParser.parse("[1,2,3,4][1]")));
    }

    @Test
    void operators_are_grouped_from_left_to_right() {
        assert_result(5, "10 - 3 - 2");
        assert_result(9, "10 - 3 + 2");
        assert_result(5., "100 / 10 / 2");
        assert_result(50., "20 / 2 * 5");
        assert_result(9, "2 + 3 * 4 - 5");
        assert_result(9, "10 - (3 - 2)");
        // Assignments are grouped from right to left.
        assert_result(6, "a ?= 0", "b ?= 0", "a = b = 3", "a + b");
    }

    @Test
    void logical_operators_bind_weaker_than_comparisons() {
        final Object[][] tests = {
                {"x == 1 & y == 2", true},
                {"x == 1 & y == 3", false},
                {"x == 1 | y == 3", true},
                {"x == 2 | y == 3", false},
                {"x < 5 & y < 5", true},
                {"x + 1 == 2 & y * 2 == 4", true},
                // '&' binds stronger than '|'
                {"true | false & false", true},
                {"false & false | true", true},
                {"(true | false) & false", false},
                {"!false & x == 1", true},
        };
        for (Object[] test : tests)
            assert_result((boolean) test[1], "x ?= 1", "y ?= 2", (String) test[0]);
    }

    @Test
    void minus_works_without_spaces() {
        assert_result(7, "10-3");
        assert_result(5, "10-3-2");
        assert_result(7, "10 -3");
        assert_result(13, "10--3");
        assert_result(10, "10-0");
        assert_result(4, "10-2*3");
        assert_result(4, "x ?= 5", "x-1");
        assert_result(4, "x ?= [5]", "x[0]-1");
        assert_result(1.5, "(1+2)-1.5");
        assert_result(3, "e1 ?= 2", "5 -e1");
    }

    @Test
    void minus_works_as_sign() {
        assert_result(-5, "-5");
        assert_result(-6, "2*-3");
        assert_result(-2, "[1,-2][1]");
        assert_result(-5, "x ?= 5", "-x");
        assert_result(-9, "x ?= 5", "2 * -x + 1");
        assert_result(5, "x ?= 5", "- -x");
        assert_result(-1.5, "x ?= {'a':1.5}", "-x.a");
        assert_result(-6, "x ?= 5", "-(x + 1)");
        assert_result(Long.MIN_VALUE, "-9223372036854775808");
    }

    @Test
    void members_can_have_any_name() {
        assert_result(1, "m ?= {'enabled':1}", "m.enabled");
        assert_result(2, "m ?= {'E1':{'e':2}}", "m.E1.e");
        assert_result(6, "m ?= {'and':1, 'or':2, 'not':3}", "m.and + m.or + m.not");
        assert_result(true, "and ?= 1", "or ?= 2", "and == 1 and or == 2");
        assert_result(3, "android ?= 1", "notes ?= 2", "android + notes");
    }

    @Test
    void index_works_on_members() {
        final String init = "m ?= {'a':[1,{'b':[2,3]}]}";
        assert_result(1, init, "m.a[0]");
        assert_result(3, init, "m.a[1].b[1]");
        assert_result(2, init, "m['a'][1]['b'][0]");
        assert_result(16, init, "10 + m.a[1].b[1] * 2");
        assert_result(7, init, "m.a[0] = 7", "m.a[0]");
    }

    @Test
    void syntax_errors_name_the_position() {
        final String[][] tests = {
                // Missing operators
                {"a b", "Operator expected before 'b' at column 3"},
                {"a @ 1", "Operator expected before '@' at column 3"},
                {"1 2", "Operator expected before '2' at column 3"},
                {"a 'text'", "Operator expected before 'text' at column 3"},
                {"1 {}", "Operator expected before '{' at column 3"},
                {"a not b", "Operator expected before 'not' at column 3"},
                {"a[1 2]", "Operator expected before '2' at column 5"},
                // Missing operands
                {"a &", "Operand expected after '&' at column 3"},
                {"a && ", "Operand expected after '&&' at column 3"},
                {"a and", "Operand expected after 'and' at column 3"},
                {"not", "Operand expected after 'not' at column 1"},
                {"!", "Operand expected after '!' at column 1"},
                {"a + * 1", "Operand expected before '*' at column 5"},
                {"a = = 1", "Operand expected before '=' at column 5"},
                {"a === 1", "Operand expected after '==' at column 3"},
                {"a += 1", "Operand expected after '+' at column 3"},
                {"// text", "Operand expected before '/' at column 1"},
                {"a.", "Name expected after '.' at column 2"},
                {"a.1", "Name expected after '.' at column 2"},
                // Brackets and lists
                {"(1 + 2", "Missing ')' for '(' at column 1"},
                {"abs(1", "Missing ')' for '(' at column 4"},
                {"[1, 2", "Missing ']' for '[' at column 1"},
                {"{'a':1", "Missing '}' for '{' at column 1"},
                {"()", "Expression expected before ')' at column 2"},
                {"[1,]", "Expression expected before ']' at column 4"},
                {"{1:}", "Expression expected before '}' at column 4"},
                {"{:1}", "Expression expected before ':' at column 2"},
                {"{1}", "':' expected before '}' at column 3"},
                {"1 + 2)", "Unexpected ')' at column 6"},
                {"(1, 2)", "Unexpected ',' at column 3"},
                {"1 (2)", "Unexpected '(' at column 3"},
                {"a[1,2]", "Index operator '[]' needs exactly one argument at column 2"},
                // Illegal tokens
                {"a ? 1 : 2", "Unexpected '?' at column 3"},
                {"1 + 'abc", "Missing string delimiter at column 5"},
                {"1 + 1e", "missing exponent in number at column 5"},
                // Positions are counted in characters, starting with 1.
                {"'\u00e4\u00f6' 1", "Operator expected before '1' at column 6"},
                {"a = 1;\n b = * 2", "Operand expected before '*' at line 2, column 6"},
                {"", "The expression is empty"},
                {" ; ", "The expression is empty"},
        };
        for (String[] test : tests)
            assertEquals(test[1], assertThrows(ExpressionException.class, () -> ExpressionParser.parse(test[0]), test[0])
                    .getMessage(), test[0]);
    }

    @Test
    void logical_operators_have_alternative_names() {
        final Object[][] tests = {
                {"true && false", false},
                {"true || false", true},
                {"true and false", false},
                {"true or false", true},
                {"not true", false},
                {"not not true", true},
                {"not(1 == 2)", true},
                {"(true)and(false)", false},
                // The precedence is the same as for '&' and '|'
                {"true or false and false", true},
                {"true || false && false", true},
                // "not" binds weaker than comparisons but stronger than "and"
                {"not 1 == 2", true},
                {"not false and false", false},
                {"1 == 1 and not 2 == 3", true},
                // The right side is skipped if the result is known
                {"false and unknown == 1", false},
                {"true or unknown == 1", true},
                {"false && unknown == 1", false},
        };
        for (Object[] test : tests)
            assert_result((boolean) test[1], (String) test[0]);
    }

    @Test
    void incomplete_expressions_are_rejected() {
        final String[] tests = {
                "(1 + 2",
                "()",
                "1 + ()",
                "abs(",
                "abs(1",
                "[",
                "[1",
                "[1,",
                "[,1]",
                "[1,]",
                "{",
                "{'a'",
                "{'a'}",
                "{'a':",
                "{'a':1",
                "{'a':1,",
                "{:1}",
                "1,",
                ",1",
                "1)",
                "1]",
                "1 2",
                "a =",
                "1 <",
                "1 >",
                "!",
                "-",
                "a.",
                ".a",
                "a.[0]",
                "a..b",
                "1::2",
        };
        for (String expression : tests)
            assertThrows(ExpressionException.class, () -> ExpressionParser.parse(expression), expression);
        // Empty lists and maps are still possible.
        assert_result(new Data.Array(new ArrayList<>()), "[]");
        assert_result(new Data.Map(new HashMap<>()), "{}");
    }

    private static void assert_text_result(String expected, String... statements) {
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertEquals(expected, execute_all(statements).toString()), () -> Arrays.toString(statements));
    }

    @Test
    void same_object_on_both_sides() {
        // Assignments
        assert_text_result("1", "a ?= 1", "a = a");
        assert_text_result("1", "a ?= 1", "a ?= a");
        assert_text_result("2", "a ?= {'b':2}", "a = a.b", "a");
        // Operators
        assert_text_result("2", "a ?= 1", "a + a");
        assert_text_result("false", "a ?= {'b':{'b':1}}", "a == a.b");
        assert_text_result("false", "a ?= {'b':{'b':1}}", "a.b == a");
        assert_text_result("false", "a ?= [1]", "a == [a]");
        assert_text_result("true", "a ?= [1]", "a == a");
        assert_text_result("true", "a ?= {'x':1}", "a.x = a", "b ?= {'x':1}", "b.x = b", "a == b");
        // Index
        assertEquals("Illegal index type '[1]'",
                assertThrows(ExpressionException.class, () -> execute_all("a ?= [1]", "a[a]")).getMessage());
        assertThrows(ExpressionException.class, () -> execute_all("a ?= {'b':1}", "a[a]"));
    }

    @Test
    void division_by_zero_is_an_error() {
        for (String expression : new String[]{"1 / 0", "-1 / 0", "0 / 0", "1 / 0.0", "1.5 : 0"})
            assert_error("Division by 0", expression, create_global_data());
        assert_result(0.5, "1 / 2");
        assert_result(0., "0 / 5");
        assert_result(-1.5, "-6 : 4");
        for (String expression : new String[]{"5 % 0", "5.0 % 0", "5 % 0.0"})
            assert_error("", expression, create_global_data());
        assert_result(-3, "-7 % 4");
        assert_result(0, "-9223372036854775808 % -1");
    }

    @Test
    void sequence_stops_at_first_error() throws ExpressionException {
        final GlobalData context = create_global_data();
        ExpressionParser.execute("v ?= 1", context);
        for (String expression : new String[]{"nope = 1; v = 2", "1 + true; v = 2", "5 % 0; v = 2"})
            assertThrows(ExpressionException.class, () -> ExpressionParser.execute(expression, context), expression);
        assertEquals(new Data.Integer(1), ExpressionParser.execute("v", context));
    }

    @Test
    void arithmetic_with_null_names_the_operator() {
        final String[][] tests = {
                {"null + 1", "'+'"},
                {"1 + null", "'+'"},
                {"null - 1", "'-'"},
                {"null * 2", "'*'"},
                {"2 / null", "'/'"},
                {"null % 2", "'%'"},
        };
        for (String[] test : tests)
            assert_error("Wrong argument types for " + test[1], test[0], create_global_data());
    }

    @Test
    void only_matching_types_can_be_compared() {
        final String[][] tests = {
                {"'a'", "1"},
                {"1", "'a'"},
                {"'1'", "1"},
                {"null", "'a'"},
                {"true", "false"},
                {"true", "1"},
                {"[1]", "[2]"},
                {"{'a':1}", "1"},
        };
        for (String operator : new String[]{"<", "<=", ">", ">="}) {
            for (String[] test : tests)
                assert_error("'" + operator + "' supports only", test[0] + " " + operator + " " + test[1], create_global_data());
            // Errors of the operands are not hidden.
            assert_error("Division by 0", "1 / 0 " + operator + " 1", create_global_data());
        }
        assert_result(true, "1 < 2");
        assert_result(false, "2 < 2");
        assert_result(true, "2 <= 2");
        assert_result(false, "3 <= 2.5");
        assert_result(true, "3 > 2.5");
        assert_result(false, "2 > 2");
        assert_result(true, "2 >= 2");
        assert_result(false, "1 >= 2");
        assert_result(true, "'a' < 'b'");
        assert_result(false, "'b' <= 'a'");
        assert_result(true, "'b' > 'a'");
        assert_result(true, "'a' >= 'a'");
        // Can always be checked for equality
        assert_result(false, "'a' == 1");
        assert_result(true, "'a' != 1");
    }

    @Test
    void and_or_skip_right_side_if_result_is_known() throws ExpressionException {
        final GlobalData context = create_global_data();
        RFsmExpressionDatamodel.add_internal_functions_to_wrapper(context.actions);
        ExpressionParser.execute("v ?= 1", context);

        final Object[][] tests = {
                // "u" is not defined
                {"isDefined(u) & u == 1", false},
                {"isDefined(u) & u.a & u.b == 1", false},
                {"!isDefined(u) | u == 1", true},
                {"true | false & u", true},
                // "v" is defined
                {"isDefined(v) & v == 1", true},
                {"isDefined(v) & v == 2", false},
                {"!isDefined(v) | v == 1", true},
                {"!isDefined(v) | v == 2", false},
                // The assignment must not be executed
                {"false & (v = 2) == 2", false},
                {"true | (v = 2) == 2", true},
                {"v == 1", true},
        };
        for (Object[] test : tests)
            assertEquals(Data.Boolean.fromBoolean((boolean) test[1]),
                    ExpressionParser.execute((String) test[0], context), (String) test[0]);

        // The right side is needed or the left side is illegal.
        for (String expression : new String[]{"true & u", "false | u", "u & false", "u | true",
                "true & 1", "false | 1", "1 & false", "1 | true"})
            assert_error("", expression, context);
    }
}
