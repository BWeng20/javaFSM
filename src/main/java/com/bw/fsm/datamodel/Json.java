package com.bw.fsm.datamodel;

import com.bw.fsm.Data;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Converts JSON to {@link Data}.
 */
public final class Json {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private Json() {
    }

    /**
     * Converts JSON text.
     *
     * @param max_integer Integers with a larger absolute value are converted to a Double.
     * @throws IllegalArgumentException If the text is no legal JSON.
     */
    public static @NotNull Data parse(@NotNull String text, long max_integer) throws IllegalArgumentException {
        try {
            final JsonNode node = MAPPER.readTree(text);
            if (node == null || node.isMissingNode())
                throw new IllegalArgumentException("No content");
            return to_data(node, max_integer);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e.getOriginalMessage(), e);
        }
    }

    /**
     * Converts data to JSON.
     * <ul>
     * <li>Errors and sources are converted to texts.</li>
     * <li>Members of maps that are undefined are omitted.</li>
     * <li>Undefined elements of arrays and numbers that don't exist in JSON are replaced by null.</li>
     * </ul>
     */
    public static @NotNull JsonNode from_data(@Nullable Data data) {
        final JsonNodeFactory factory = MAPPER.getNodeFactory();
        if (data instanceof Data.Integer integer)
            return factory.numberNode(integer.value);
        if (data instanceof Data.Double number) {
            if (!Double.isFinite(number.value))
                return factory.nullNode();
            return number.value % 1 == 0 && Math.abs(number.value) < 1e15
                    ? factory.numberNode((long) number.value) : factory.numberNode(number.value);
        }
        if (data instanceof Data.Boolean bool)
            return factory.booleanNode(bool.value);
        if (data instanceof Data.Array array) {
            final ArrayNode node = factory.arrayNode();
            for (Data item : array.values)
                node.add(from_data(item));
            return node;
        }
        if (data instanceof Data.Map map) {
            final ObjectNode node = factory.objectNode();
            for (var member : new TreeMap<>(map.values).entrySet()) {
                if (member.getValue() != Data.None.NONE)
                    node.set(member.getKey(), from_data(member.getValue()));
            }
            return node;
        }
        if (data == null || data == Data.Null.NULL || data == Data.None.NONE)
            return factory.nullNode();
        return factory.textNode(data.toString());
    }

    /**
     * Converts JSON to data.
     *
     * @param max_integer Integers with a larger absolute value are converted to a Double.
     */
    public static @NotNull Data to_data(@NotNull JsonNode node, long max_integer) {
        if (node.isArray()) {
            List<Data> values = new ArrayList<>(node.size());
            for (JsonNode item : node)
                values.add(to_data(item, max_integer));
            return new Data.Array(values);
        } else if (node.isObject()) {
            Map<String, Data> values = new HashMap<>();
            for (var fields = node.fields(); fields.hasNext(); ) {
                var field = fields.next();
                values.put(field.getKey(), to_data(field.getValue(), max_integer));
            }
            return new Data.Map(values);
        } else if (node.isTextual()) {
            return new Data.String(node.textValue());
        } else if (node.isBoolean()) {
            return Data.Boolean.fromBoolean(node.booleanValue());
        } else if (node.isIntegralNumber() && node.canConvertToLong()
                && node.longValue() <= max_integer && node.longValue() >= -max_integer - 1) {
            return new Data.Integer(node.longValue());
        } else if (node.isNumber()) {
            if (Double.isInfinite(node.doubleValue()))
                throw new IllegalArgumentException("Number out of range");
            return new Data.Double(node.doubleValue());
        } else {
            return Data.Null.NULL;
        }
    }
}
