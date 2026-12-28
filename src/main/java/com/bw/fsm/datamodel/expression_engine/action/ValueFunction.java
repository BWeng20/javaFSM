package com.bw.fsm.datamodel.expression_engine.action;

import com.bw.fsm.Data;
import com.bw.fsm.actions.Action;
import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.datamodel.GlobalData;
import com.bw.fsm.datamodel.Json;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Functions of the expression language to convert, search and round values.
 * All of them depend only on their arguments.
 */
public final class ValueFunction implements Action {

    private interface Function {
        /**
         * @throws ExpressionException With the reason. The name of the function is added by the caller.
         */
        @NotNull Data execute(@NotNull List<Data> arguments) throws ExpressionException;
    }

    private static final String WRONG_TYPE = "Wrong argument type";

    private final String name;
    private final int min_arguments;
    private final int max_arguments;
    private final Function function;

    private ValueFunction(@NotNull String name, int min_arguments, int max_arguments, @NotNull Function function) {
        this.name = name;
        this.min_arguments = min_arguments;
        this.max_arguments = max_arguments;
        this.function = function;
    }

    /**
     * Adds all functions of this class.
     */
    public static void add_functions_to_wrapper(@NotNull ActionWrapper actions) {
        for (ValueFunction function : List.of(
                new ValueFunction("default", 2, 2, ValueFunction::default_value),
                new ValueFunction("toNumber", 1, 1, ValueFunction::to_number),
                new ValueFunction("parseJson", 1, 1, ValueFunction::parse_json),
                new ValueFunction("keys", 1, 1, ValueFunction::keys),
                new ValueFunction("contains", 2, 2, ValueFunction::contains),
                new ValueFunction("substring", 2, 3, ValueFunction::substring),
                new ValueFunction("split", 2, 2, ValueFunction::split),
                new ValueFunction("round", 1, 1, arguments -> round(arguments.get(0), RoundingMode.HALF_UP)),
                new ValueFunction("floor", 1, 1, arguments -> round(arguments.get(0), RoundingMode.FLOOR)),
                new ValueFunction("min", 1, Integer.MAX_VALUE, arguments -> select(arguments, -1)),
                new ValueFunction("max", 1, Integer.MAX_VALUE, arguments -> select(arguments, 1)))) {
            actions.add_action(function.name, function);
        }
    }

    @Override
    public @NotNull Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws ExpressionException {
        if (arguments.size() < min_arguments || arguments.size() > max_arguments)
            throw new ExpressionException(String.format("Wrong number of arguments for '%s'.", name));
        // Only "default" can handle arguments that can't be evaluated.
        if (!name.equals("default")) {
            for (Data argument : arguments)
                if (argument instanceof Data.Error error)
                    throw new ExpressionException(error.toString());
        }
        final Data result;
        try {
            result = function.execute(arguments);
        } catch (ExpressionException e) {
            throw new ExpressionException(String.format("%s for '%s'.", e.getMessage(), name));
        }
        if (result instanceof Data.Error error)
            throw new ExpressionException(error.toString());
        return result;
    }

    /**
     * Returns the first argument or, if it is missing, null or can't be evaluated, the second one.
     */
    private static @NotNull Data default_value(@NotNull List<Data> arguments) {
        final Data value = arguments.get(0);
        return switch (value.type) {
            case Error, None, Null -> arguments.get(1);
            default -> value;
        };
    }

    private static @NotNull Data to_number(@NotNull List<Data> arguments) throws ExpressionException {
        final Data value = arguments.get(0);
        if (value.is_numeric())
            return value;
        if (!(value instanceof Data.String text))
            throw new ExpressionException(WRONG_TYPE);
        final String number = text.value.strip();
        try {
            return new Data.Integer(Long.parseLong(number));
        } catch (NumberFormatException e) {
            // No integer
        }
        try {
            // BigDecimal doesn't accept "NaN", "Infinity" or type suffixes.
            final double d = new BigDecimal(number).doubleValue();
            if (!Double.isInfinite(d))
                return new Data.Double(d);
        } catch (NumberFormatException e) {
            // No number
        }
        throw new ExpressionException(String.format("'%s' is not a legal number", text));
    }

    private static @NotNull Data parse_json(@NotNull List<Data> arguments) throws ExpressionException {
        if (!(arguments.get(0) instanceof Data.String text))
            throw new ExpressionException(WRONG_TYPE);
        try {
            return Json.parse(text.value, Long.MAX_VALUE);
        } catch (IllegalArgumentException e) {
            throw new ExpressionException(String.format("Illegal JSON (%s)", e.getMessage()));
        }
    }

    private static @NotNull Data to_array(@NotNull Collection<String> items) {
        List<Data> values = new ArrayList<>(items.size());
        for (String item : items)
            values.add(new Data.String(item));
        return new Data.Array(values);
    }

    /**
     * The keys are sorted, as the order inside the map is random.
     */
    private static @NotNull Data keys(@NotNull List<Data> arguments) throws ExpressionException {
        if (arguments.get(0) instanceof Data.Map map)
            return to_array(new TreeSet<>(map.values.keySet()));
        throw new ExpressionException(WRONG_TYPE);
    }

    private static @NotNull Data contains(@NotNull List<Data> arguments) throws ExpressionException {
        final Data container = arguments.get(0);
        final Data value = arguments.get(1);
        if (container instanceof Data.String text && value instanceof Data.String part)
            return Data.Boolean.fromBoolean(text.value.contains(part.value));
        if (container instanceof Data.Array array)
            return Data.Boolean.fromBoolean(array.values.stream().anyMatch(item -> item.equals(value)));
        // Same conversion of the key as for "map[key]".
        if (container instanceof Data.Map map)
            return Data.Boolean.fromBoolean(map.values.containsKey(value.to_text()));
        throw new ExpressionException(WRONG_TYPE);
    }

    private static int position(@NotNull Data argument) throws ExpressionException {
        final Long position = Data.numeric_to_integer(argument);
        if (position == null)
            throw new ExpressionException(WRONG_TYPE);
        if (position < 0)
            throw new ExpressionException(String.format("Illegal position %d", position));
        return (int) Math.min(position, Integer.MAX_VALUE);
    }

    /**
     * Same meaning of the positions as in JavaScript, but negative ones are an error, as they are
     * normally the result of a failed "indexOf".
     */
    private static @NotNull Data substring(@NotNull List<Data> arguments) throws ExpressionException {
        if (!(arguments.get(0) instanceof Data.String text))
            throw new ExpressionException(WRONG_TYPE);
        final int length = text.value.codePointCount(0, text.value.length());
        final int start = Math.min(position(arguments.get(1)), length);
        final int end = arguments.size() > 2 ? Math.min(position(arguments.get(2)), length) : length;
        if (end <= start)
            return new Data.String("");
        final int start_offset = text.value.offsetByCodePoints(0, start);
        return new Data.String(text.value.substring(start_offset, text.value.offsetByCodePoints(start_offset, end - start)));
    }

    private static @NotNull Data split(@NotNull List<Data> arguments) throws ExpressionException {
        if (!(arguments.get(0) instanceof Data.String text && arguments.get(1) instanceof Data.String separator))
            throw new ExpressionException(WRONG_TYPE);
        if (separator.value.isEmpty())
            return to_array(text.value.codePoints().mapToObj(Character::toString).toList());
        List<String> items = new ArrayList<>();
        int start = 0;
        for (int end; (end = text.value.indexOf(separator.value, start)) >= 0; start = end + separator.value.length())
            items.add(text.value.substring(start, end));
        items.add(text.value.substring(start));
        return to_array(items);
    }

    private static @NotNull Data round(@NotNull Data argument, @NotNull RoundingMode mode) throws ExpressionException {
        if (argument instanceof Data.Integer)
            return argument;
        if (!(argument instanceof Data.Double number))
            throw new ExpressionException(WRONG_TYPE);
        // Larger doubles are not representable as integer, but have no fraction anyway.
        if (!(Math.abs(number.value) < 0x1p63))
            return argument;
        return new Data.Integer(new BigDecimal(number.value).setScale(0, mode).longValueExact());
    }

    /**
     * Selects one of the numbers. They are given as arguments or as one array.
     *
     * @param wanted Order of the selected number compared to the other ones, -1 or 1.
     */
    private static @NotNull Data select(@NotNull List<Data> arguments, int wanted) throws ExpressionException {
        final List<Data> numbers = arguments.size() == 1 && arguments.get(0) instanceof Data.Array array
                ? array.values
                : arguments;
        Data selected = null;
        for (Data number : numbers) {
            if (!number.is_numeric())
                throw new ExpressionException(WRONG_TYPE);
            final boolean is_better;
            if (selected == null) {
                is_better = true;
            } else if (number instanceof Data.Integer value && selected instanceof Data.Integer best) {
                // Not all integers can be represented by a double.
                is_better = Long.compare(value.value, best.value) == wanted;
            } else {
                final double value = number.as_number().doubleValue();
                final double best = selected.as_number().doubleValue();
                is_better = wanted < 0 ? value < best : value > best;
            }
            if (is_better)
                selected = number;
        }
        if (selected == null)
            throw new ExpressionException("At least one number is needed");
        return selected;
    }
}
