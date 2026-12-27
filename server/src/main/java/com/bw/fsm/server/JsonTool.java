package com.bw.fsm.server;

import com.bw.fsm.Data;
import com.bw.fsm.RequestException;
import com.bw.fsm.datamodel.Json;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/**
 * Reads and writes messages.
 */
final class JsonTool {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private JsonTool() {
    }

    /**
     * Never throws an exception, as traces must not have an effect on the session.
     */
    static JsonNode from_data(Data data) {
        try {
            return Json.from_data(data);
        } catch (RuntimeException | StackOverflowError e) {
            // E.g. an object that contains itself or is modified by some other thread.
            return JsonNodeFactory.instance.textNode("<not available>");
        }
    }

    static JsonNode parse(String text) throws RequestException {
        try {
            return MAPPER.readTree(text);
        } catch (JsonProcessingException e) {
            throw new RequestException("Illegal request: " + e.getOriginalMessage());
        }
    }

    static String to_text(JsonNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
