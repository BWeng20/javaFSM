package com.bw.fsm.expressionEngine;

import com.bw.fsm.Data;
import com.bw.fsm.Log;
import com.bw.fsm.StaticOptions;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.expressionEngine.ExpressionLexer.Location;
import com.bw.fsm.expressionEngine.expression.*;
import com.bw.fsm.expressionEngine.expression.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BinaryOperator;
import java.util.function.UnaryOperator;

/**
 * Static tool class to process expressions.
 */
public final class ExpressionParser {

    private static final int NO_PRIORITY = 0xff;

    /**
     * Internal item for the parser stack, with the location of its first token.<br>
     * Contains either a token or an expression.
     */
    private record Item(@Nullable Token<?> token, @Nullable Expression expression, @NotNull Location location) {

        Item(@NotNull Token<?> token, @NotNull Location location) {
            this(token, null, location);
        }

        Item(@NotNull Expression expression, @NotNull Location location) {
            this(null, expression, location);
        }

        /**
         * Checks if the item is a value, in contrast to operators and separators.
         */
        boolean is_operand() {
            return expression != null || token instanceof Token.Identifier;
        }

        boolean is_operator() {
            return token instanceof Token.Operator;
        }

        boolean is_dot() {
            return token instanceof Token.Separator separator && separator.value == '.';
        }

        /**
         * Converts an operand to an expression. Remaining identifiers are variables.
         */
        @NotNull Expression to_expression() {
            return expression != null ? expression : new Variable(String.valueOf(token));
        }

        @Override
        public String toString() {
            return expression != null ? "{expression:" + expression + "}" : "{token:" + token + "}";
        }
    }

    /**
     * @param stop The char that stopped the parser or '\0' at the end of the text.
     */
    private record SubExpression(char stop, @Nullable Expression expression) {
    }

    private final ExpressionLexer lexer;

    private ExpressionParser(@NotNull ExpressionLexer lexer) {
        this.lexer = lexer;
    }

    /**
     * Error for the token at the location.
     */
    private @NotNull ExpressionException unexpected(@NotNull Location location) {
        return lexer.error_at("Unexpected " + lexer.quoted_text_at(location), location);
    }

    /**
     * Error if something is missing before the token at the location.
     */
    private @NotNull ExpressionException expected_before(@NotNull String what, @NotNull Location location) {
        return lexer.error_at(what + " expected before " + lexer.quoted_text_at(location), location);
    }

    /**
     * Error if something is missing after the token at the location.
     */
    private @NotNull ExpressionException expected_after(@NotNull String what, @NotNull Location location) {
        return lexer.error_at(what + " expected after " + lexer.quoted_text_at(location), location);
    }

    /**
     * Error if the bracket at the location is not closed.
     */
    private @NotNull ExpressionException missing_stop(char stop, @NotNull Location open) {
        return lexer.error_at("Missing '" + stop + "' for " + lexer.quoted_text_at(open), open);
    }

    /**
     * Parse a member list, stops at the matching stop char.
     *
     * @param open Location of the opening bracket, that is already consumed.
     */
    private @NotNull List<Pair> parse_member_list(char stop, @NotNull Location open) throws ExpressionException {
        List<Pair> r = new ArrayList<>();
        while (true) {
            SubExpression key = parse_sub_expression(':', stop);
            if (key.stop == '\0')
                throw missing_stop(stop, open);
            if (key.expression == null) {
                // Special case: empty member list
                if (r.isEmpty() && key.stop == stop)
                    return r;
                throw expected_before("Expression", lexer.token_location());
            }
            if (key.stop != ':')
                throw expected_before("':'", lexer.token_location());

            SubExpression value = parse_sub_expression(',', stop);
            if (value.stop == '\0')
                throw missing_stop(stop, open);
            if (value.expression == null)
                throw expected_before("Expression", lexer.token_location());
            r.add(new Pair(key.expression, value.expression));
            if (value.stop == stop)
                return r;
        }
    }

    /**
     * Parse an argument list, stops at the matching stop char.
     *
     * @param open Location of the opening bracket, that is already consumed.
     */
    private @NotNull List<Expression> parse_argument_list(char stop, @NotNull Location open)
            throws ExpressionException {
        List<Expression> r = new ArrayList<>();
        while (true) {
            SubExpression argument = parse_sub_expression(',', stop);
            if (argument.stop == '\0')
                throw missing_stop(stop, open);
            if (argument.expression == null) {
                // Special case: empty argument list
                if (r.isEmpty() && argument.stop == stop)
                    return r;
                throw expected_before("Expression", lexer.token_location());
            }
            r.add(argument.expression);
            if (argument.stop == stop)
                return r;
        }
    }

    /**
     * Parse the content of round brackets.
     *
     * @param open Location of the opening bracket, that is already consumed.
     */
    private @NotNull Expression parse_group(@NotNull Location open) throws ExpressionException {
        SubExpression group = parse_sub_expression(')');
        if (group.stop != ')')
            throw missing_stop(')', open);
        if (group.expression == null)
            throw expected_before("Expression", lexer.token_location());
        return group.expression;
    }

    /**
     * Parse an expression, returning a re-usable expression.
     */
    public static @NotNull Expression parse(@NotNull String text) throws ExpressionException {
        return new ExpressionParser(new ExpressionLexer(text)).parse_all();
    }

    /**
     * Parse a condition, returning a re-usable expression.<br>
     * Conditions must not have side effects, so assignments are rejected.
     */
    public static @NotNull Expression parse_condition(@NotNull String text) throws ExpressionException {
        return new ExpressionParser(new ExpressionLexer(text, true)).parse_all();
    }

    private @NotNull Expression parse_all() throws ExpressionException {
        Expression expression = parse_sub_expression('\0').expression;
        if (expression == null)
            throw new ExpressionException("The expression is empty");
        return expression;
    }

    /**
     * Parses and executes an expression.<br>
     * If possible, please use "parse" and re-use the parsed expressions.
     */
    public static @NotNull Data execute(@NotNull String source, @NotNull GlobalData context)
            throws ExpressionException {
        if (StaticOptions.debug)
            Log.debug("execute: %s", source);
        Data r = parse(source).execute(context, false);
        if (StaticOptions.debug)
            Log.debug("result: %s", r);
        return r;
    }

    private static boolean contains(char @NotNull [] stops, char stop) {
        for (char x : stops)
            if (x == stop) return true;
        return false;
    }

    /**
     * Get the operator if the name is used as one, otherwise null.<br>
     * "and", "or" and "not" are also legal names for members, the first two also for variables.
     */
    private static @Nullable Operator name_to_operator(@NotNull String name, @Nullable Item previous) {
        final boolean after_operand = previous != null && previous.is_operand();
        return switch (name) {
            case "and" -> after_operand ? Operator.And : null;
            case "or" -> after_operand ? Operator.Or : null;
            case "not" -> after_operand || (previous != null && previous.is_dot()) ? null : Operator.NotWord;
            default -> null;
        };
    }

    private static @Nullable Item last(@NotNull List<Item> stack) {
        return stack.isEmpty() ? null : stack.getLast();
    }

    private static @NotNull Item pop(@NotNull List<Item> stack) {
        return stack.removeLast();
    }

    /**
     * Translate the lexer tokens and put them to the stack. Resolve method calls and sub-expressions.<br>
     * The result will be a stack sequence of identifier / operators / expressions.<br>
     * All remaining "Identifier" are variables.
     */
    private @NotNull SubExpression parse_sub_expression(char @NotNull ... stops) throws ExpressionException {
        List<Expression> expressions = new ArrayList<>();
        List<Item> stack = new ArrayList<>();
        char stop = '\0';
        Loop:
        while (true) {
            final Item previous = last(stack);
            final boolean after_operand = previous != null && previous.is_operand();
            Token<?> t;
            try {
                t = lexer.next_token_in_context(stops, after_operand);
            } catch (ExpressionException e) {
                throw lexer.error_at(e.getMessage(), lexer.token_location());
            }
            final Location location = lexer.token_location();
            if (t instanceof Token.Identifier identifier) {
                Operator operator = name_to_operator(identifier.value, previous);
                if (operator != null)
                    t = new Token.Operator(operator);
            } else if (t instanceof Token.Operator operator && operator.value == Operator.Minus && !after_operand) {
                t = new Token.Operator(Operator.Negate);
            }
            switch (t.type) {
                case EOE -> {
                    break Loop;
                }
                case Null, TString, Boolean, Number -> stack.add(new Item(new Constant(t.as_data()), location));
                case Identifier, Operator -> stack.add(new Item(t, location));
                case Bracket -> {
                    final char br = (Character) t.value;
                    switch (br) {
                        case '(' -> {
                            if (previous == null || previous.is_operator()) {
                                stack.add(new Item(parse_group(location), location));
                            } else if (previous.token instanceof Token.Identifier identifier) {
                                pop(stack);
                                stack.add(new Item(new Method(identifier.value, parse_argument_list(')', location)),
                                        previous.location));
                            } else {
                                throw unexpected(location);
                            }
                        }
                        case '[' -> {
                            // In "a.b[0]" the index belongs to "a.b", not to "b".
                            fold_trailing_member_access(stack);
                            Item operand = last(stack);
                            if (operand == null || operand.is_operator()) {
                                // Without an operand it's an array.
                                stack.add(new Item(new Array(parse_argument_list(']', location)), location));
                            } else if (operand.is_operand()) {
                                pop(stack);
                                List<Expression> v = parse_argument_list(']', location);
                                if (v.size() != 1)
                                    throw lexer.error_at("Index operator '[]' needs exactly one argument", location);
                                stack.add(new Item(new Index(operand.to_expression(), v.getFirst()), operand.location));
                            } else {
                                throw unexpected(location);
                            }
                        }
                        case '{' -> stack.add(new Item(new Map(parse_member_list('}', location)), location));
                        default -> {
                            if (contains(stops, br)) {
                                stop = br;
                                break Loop;
                            }
                            throw unexpected(location);
                        }
                    }
                }
                case Separator -> {
                    final char sep = (Character) t.value;
                    if (contains(stops, sep)) {
                        stop = sep;
                        break Loop;
                    } else if (sep == '.') {
                        // Resolve "a.b" in "a.b.c", so that at most one '.' is pending.
                        fold_trailing_member_access(stack);
                        stack.add(new Item(t, location));
                    } else {
                        throw unexpected(location);
                    }
                }
                case ExpressionSeparator -> take_expression(stack, expressions);
                default -> throw unexpected(location);
            }
        }
        take_expression(stack, expressions);
        return new SubExpression(stop, switch (expressions.size()) {
            case 0 -> null;
            case 1 -> expressions.getFirst();
            default -> new Sequence(expressions);
        });
    }

    /**
     * Converts the complete stack to one expression and adds it to the list.
     */
    private void take_expression(@NotNull List<Item> stack, @NotNull List<Expression> expressions)
            throws ExpressionException {
        if (stack.isEmpty())
            return;
        expressions.add(stack_to_expression(stack));
        if (!stack.isEmpty())
            throw expected_before("Operator", stack.getFirst().location);
    }

    /**
     * Creates the expression for "left.right".<br>
     * The right side has to be a field name or a method, otherwise null is returned.
     */
    private static @Nullable Expression create_member_access(@NotNull Expression left, @NotNull Expression right) {
        if (right instanceof Variable variable) {
            return new MemberAccess(left, variable.name);
        } else if (right instanceof Method method) {
            List<Expression> arguments = new ArrayList<>(method.arguments.size() + 1);
            arguments.add(left);
            arguments.addAll(method.arguments);
            return new Method(method.method, arguments);
        } else {
            return null;
        }
    }

    /**
     * If the stack ends with "left.right", both are replaced by the matching expression.
     */
    private void fold_trailing_member_access(@NotNull List<Item> stack) throws ExpressionException {
        final int size = stack.size();
        if (size >= 3 && stack.get(size - 2).is_dot()
                && stack.get(size - 3).is_operand() && stack.get(size - 1).is_operand()) {
            Item right = pop(stack);
            Item dot = pop(stack);
            Item left = pop(stack);
            Expression expression = create_member_access(left.to_expression(), right.to_expression());
            if (expression == null)
                throw expected_after("Name", dot.location);
            stack.add(new Item(expression, left.location));
        }
    }

    /**
     * Replaces the item at the index and both neighbours with the result of the function.<br>
     * The function is called with the neighbours, they must be expressions.
     * If it returns null, the right one is illegal.
     *
     * @param right_name Description of the right neighbour for errors.
     */
    private void fold_stack_at(@NotNull List<Item> stack, int idx, @NotNull String right_name,
                               @NotNull BinaryOperator<Expression> f) throws ExpressionException {
        final Location location = stack.get(idx).location;
        if (idx == 0 || stack.get(idx - 1).expression == null)
            throw expected_before("Operand", location);
        if (idx + 1 >= stack.size() || stack.get(idx + 1).expression == null)
            throw expected_after(right_name, location);
        Expression right = stack.remove(idx + 1).expression;
        stack.remove(idx);
        Item left = stack.get(idx - 1);
        Expression expression = f.apply(left.expression, right);
        if (expression == null)
            throw expected_after(right_name, location);
        stack.set(idx - 1, new Item(expression, left.location));
    }

    /**
     * Replaces the unary operator at the index and its operand with the result of the function.
     */
    private void fold_unary_at(@NotNull List<Item> stack, int idx, @NotNull UnaryOperator<Expression> f)
            throws ExpressionException {
        final Location location = stack.get(idx).location;
        if (idx + 1 >= stack.size() || stack.get(idx + 1).expression == null)
            throw expected_after("Operand", location);
        Expression operand = stack.remove(idx + 1).expression;
        stack.set(idx, new Item(f.apply(operand), location));
    }

    private static int priority(@NotNull Operator operator) {
        return switch (operator) {
            case Not, Negate -> 3;
            case Multiply, Divide, Modulus -> 5;
            case Plus, Minus -> 6;
            case Less, LessEqual, Greater, GreaterEqual -> 9;
            case Equal, NotEqual -> 10;
            case NotWord -> 12;
            case And -> 14;
            case Or -> 15;
            case Assign, AssignUndefined -> 16;
        };
    }

    /**
     * Unary operators and assignments are grouped from right to left,
     * all others from left to right: "10 - 3 - 2" is "(10 - 3) - 2".
     */
    private static boolean is_right_to_left(@NotNull Operator operator) {
        return switch (operator) {
            case Not, NotWord, Negate, Assign, AssignUndefined -> true;
            default -> false;
        };
    }

    /**
     * Creates an expression from the contents of the parser-stack.
     * Items that don't belong to it remain on the stack.
     */
    private @NotNull Expression stack_to_expression(@NotNull List<Item> stack) throws ExpressionException {
        while (true) {
            if (StaticOptions.debug)
                Log.debug("stack=%s", stack);
            int best_idx = 0;
            int best_idx_prio = NO_PRIORITY;
            for (int idx = 0; idx < stack.size(); ++idx) {
                Item item = stack.get(idx);
                if (item.token instanceof Token.Identifier) {
                    stack.set(idx, new Item(item.to_expression(), item.location));
                } else if (item.is_dot()) {
                    if (2 < best_idx_prio) {
                        best_idx = idx;
                        best_idx_prio = 2;
                    }
                } else if (item.token instanceof Token.Operator operator) {
                    final int prio = priority(operator.value);
                    if (prio < best_idx_prio || (prio == best_idx_prio && is_right_to_left(operator.value))) {
                        best_idx = idx;
                        best_idx_prio = prio;
                    }
                } else if (item.token != null) {
                    throw unexpected(item.location);
                }
            }
            if (best_idx_prio == NO_PRIORITY) {
                // No operator? Return first one.
                return stack.removeFirst().to_expression();
            }
            if (stack.get(best_idx).token instanceof Token.Operator token) {
                final Operator operator = token.value;
                switch (operator) {
                    case Not, NotWord -> fold_unary_at(stack, best_idx, Not::new);
                    case Negate -> fold_unary_at(stack, best_idx, Negate::new);
                    case Assign -> fold_stack_at(stack, best_idx, "Operand", Assign::new);
                    case AssignUndefined -> fold_stack_at(stack, best_idx, "Operand", AssignUndefined::new);
                    default -> fold_stack_at(stack, best_idx, "Operand",
                            (left, right) -> new com.bw.fsm.expressionEngine.expression.BinaryOperator(operator, left, right));
                }
            } else {
                fold_stack_at(stack, best_idx, "Name", ExpressionParser::create_member_access);
            }
        }
    }
}
