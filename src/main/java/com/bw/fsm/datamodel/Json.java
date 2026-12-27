package com.bw.fsm.datamodel;

import com.bw.fsm.Data;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
    public static Data parse(String text, long max_integer) throws IllegalArgumentException {
        try {
            final JsonNode node = MAPPER.readTree(text);
            if (node == null || node.isMissingNode())
                throw new IllegalArgumentException("No content");
            return to_data(node, max_integer);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e.getOriginalMessage(), e);
        }
    }

    private static Data to_data(JsonNode node, long max_integer) {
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
