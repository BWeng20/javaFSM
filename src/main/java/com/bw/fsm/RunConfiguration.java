package com.bw.fsm;

import com.bw.fsm.tracer.TraceMode;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * POJO to represent a run-configuration that can be loaded from json with schema/run_configuration_schema.json.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonAutoDetect(getterVisibility = JsonAutoDetect.Visibility.NONE)
public class RunConfiguration {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class TraceOptions {

        @JsonProperty("mode")
        public @Nullable TraceMode mode = TraceMode.STATES;

    }


    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class Options {

        @JsonProperty("trace")
        public @Nullable TraceOptions trace;
    }


    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class Machine {

        @JsonProperty("path")
        public String path;

        @JsonProperty("timeout_milliseconds")
        public int timeoutMS = 0;

        @JsonProperty("options")
        public @Nullable Options options;

        /**
         * The trace mode of this machine.
         *
         * @param default_mode Used if the machine doesn't specify a mode.
         */
        public @NotNull TraceMode get_trace_mode(@NotNull TraceMode default_mode) {
            return options == null || options.trace == null || options.trace.mode == null
                    ? default_mode : options.trace.mode;
        }
    }

    @JsonProperty("machines")
    public List<Machine> machines;

    @JsonProperty("includes")
    public @Nullable List<String> includes;

    @JsonProperty("global_options")
    public @Nullable Map<String, String> globalOptions;

    @JsonProperty("options")
    public @Nullable Map<String, String> options;

    public @NotNull TraceMode getTraceMode() {
        String traceMode = options != null ? options.get("trace:mode") : null;
        return TraceMode.fromString(traceMode);
    }

    /**
     * Loads a JSON test specification
     */
    public static @NotNull RunConfiguration fromJson(@NotNull Path path) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readValue(path.toFile(), RunConfiguration.class);
    }

    public static @NotNull RunConfiguration fromYaml(@NotNull Path path) throws IOException {

        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        return mapper.readValue(path.toFile(), RunConfiguration.class);
    }

}