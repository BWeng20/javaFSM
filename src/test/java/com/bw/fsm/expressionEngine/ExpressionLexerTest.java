package com.bw.fsm.expressionEngine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExpressionLexerTest {

    private static final char[] NO_STOPS = new char[0];

    private static void assert_token(Class<? extends Token<?>> type, Object value, Token<?> token) {
        assertInstanceOf(type, token);
        assertEquals(value, token.value);
    }

    @Test
    void numbers() throws ExpressionException {
        var l = new ExpressionLexer("123 345.123 +456 -123 1e10 1.0e10 0x123");
        assertEquals(123, l.next_number().as_double());
        assertEquals(345.123, l.next_number().as_double());
        // Leading "+" are not allowed in JSON. We will get this as operator.
        assert_token(Token.Operator.class, Operator.Plus, l.next_token());
        assert_token(Token.Integer.class, 456L, l.next_token());
        assertEquals(-123, l.next_number().as_double());
        assertEquals(1e10, l.next_number().as_double());
        assertEquals(1e10, l.next_number().as_double());
        // No hex in JSON
        assert_token(Token.Integer.class, 0L, l.next_token());
        assert_token(Token.Identifier.class, "x123", l.next_token());
        assertInstanceOf(Token.EOE.class, l.next_token());
    }

    @Test
    void names() throws ExpressionException {
        var l = new ExpressionLexer(" abc efg.xyz  . ZzZ");
        assertEquals("abc", l.next_name());
        assertEquals("efg", l.next_name());
        assert_token(Token.Separator.class, '.', l.next_token());
        assertEquals("xyz", l.next_name());
        assert_token(Token.Separator.class, '.', l.next_token());
        assertEquals("ZzZ", l.next_name());
    }

    @Test
    void strings() throws ExpressionException {
        var l = new ExpressionLexer(" \"123.2\" 'abc\\f' 'xx\\u0008xx'");
        assert_token(Token.TString.class, "123.2", l.next_token());
        assert_token(Token.TString.class, "abc\f", l.next_token());
        assert_token(Token.TString.class, "xx\bxx", l.next_token());
        assertInstanceOf(Token.EOE.class, l.next_token());
    }

    @Test
    void escape_sequences() throws ExpressionException {
        var l = new ExpressionLexer("'it\\'s' \"\\\"\" '\\u00e9\\u00E9\\u0041' '\\u00g9'");
        assert_token(Token.TString.class, "it's", l.next_token());
        assert_token(Token.TString.class, "\"", l.next_token());
        assert_token(Token.TString.class, "\u00e9\u00e9A", l.next_token());
        assertThrows(ExpressionException.class, l::next_token);
    }

    @Test
    void names_after_dot_and_minus() throws ExpressionException {
        // Names starting with 'e' must not be handled as exponent.
        var l = new ExpressionLexer(".enabled -Ex");
        assert_token(Token.Separator.class, '.', l.next_token());
        assert_token(Token.Identifier.class, "enabled", l.next_token());
        assert_token(Token.Operator.class, Operator.Minus, l.next_token());
        assert_token(Token.Identifier.class, "Ex", l.next_token());
        assertInstanceOf(Token.EOE.class, l.next_token());
    }

    @Test
    void context_of_minus() throws ExpressionException {
        var l = new ExpressionLexer("-1-1");
        assert_token(Token.Integer.class, -1L, l.next_token_in_context(NO_STOPS, false));
        assert_token(Token.Operator.class, Operator.Minus, l.next_token_in_context(NO_STOPS, true));
        assert_token(Token.Integer.class, 1L, l.next_token_in_context(NO_STOPS, false));
    }

    @Test
    void trailing_operators() throws ExpressionException {
        final Object[][] operators = {
                {"=", Operator.Assign}, {"<", Operator.Less}, {">", Operator.Greater},
                {"!", Operator.Not}, {"-", Operator.Minus}
        };
        for (Object[] operator : operators) {
            var l = new ExpressionLexer((String) operator[0]);
            assert_token(Token.Operator.class, operator[1], l.next_token());
            assertInstanceOf(Token.EOE.class, l.next_token());
        }
    }

    @Test
    void booleans_and_null() throws ExpressionException {
        var l = new ExpressionLexer(" true false 'true' TRUE null 'null'");
        assert_token(Token.Boolean.class, true, l.next_token());
        assert_token(Token.Boolean.class, false, l.next_token());
        // Check that a string "true" is still a string.
        assert_token(Token.TString.class, "true", l.next_token());
        // Check that a true is case-sensitive.
        assert_token(Token.Identifier.class, "TRUE", l.next_token());
        assertInstanceOf(Token.Null.class, l.next_token());
        assert_token(Token.TString.class, "null", l.next_token());
        assertInstanceOf(Token.EOE.class, l.next_token());
    }

    @Test
    void operators() throws ExpressionException {
        var l = new ExpressionLexer("|&=<>!+-*/:% <= >= != ==");
        for (Operator operator : new Operator[]{
                Operator.Or, Operator.And, Operator.Assign, Operator.Less, Operator.Greater, Operator.Not,
                Operator.Plus, Operator.Minus, Operator.Multiply, Operator.Divide, Operator.Divide, Operator.Modulus,
                Operator.LessEqual, Operator.GreaterEqual, Operator.NotEqual, Operator.Equal})
            assert_token(Token.Operator.class, operator, l.next_token());
        assertInstanceOf(Token.EOE.class, l.next_token());
    }
}
