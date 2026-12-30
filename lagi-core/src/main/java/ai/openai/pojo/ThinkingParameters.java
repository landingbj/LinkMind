package ai.openai.pojo;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import lombok.Data;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Optional, provider-native chat controls. Keep JSON types intact, including
 * explicit false, zero and null. No defaults or cross-provider aliases.
 */
@Data
public class ThinkingParameters {
    private static final ObjectMapper JSON = new ObjectMapper();

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonAdapter(NativeValue.class)
    private JsonNode reasoning_effort;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonAdapter(NativeValue.class)
    private JsonNode reasoning;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonAdapter(NativeValue.class)
    private JsonNode thinking;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonAdapter(NativeValue.class)
    private JsonNode enable_thinking;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonAdapter(NativeValue.class)
    private JsonNode thinking_budget;

    public static boolean isThinkingParameter(String key) {
        return "reasoning_effort".equals(key) || "reasoning".equals(key) || "thinking".equals(key)
                || "enable_thinking".equals(key) || "thinking_budget".equals(key);
    }

    public void copyThinkingParametersTo(ThinkingParameters target) {
        target.reasoning_effort = reasoning_effort;
        target.reasoning = reasoning;
        target.thinking = thinking;
        target.enable_thinking = enable_thinking;
        target.thinking_budget = thinking_budget;
    }

    /** Native SDKs receive ordinary Java values, without Jackson internals. */
    public Map<String, Object> thinkingParameters() {
        Map<String, Object> values = new LinkedHashMap<>();
        put(values, "reasoning_effort", reasoning_effort);
        put(values, "reasoning", reasoning);
        put(values, "thinking", thinking);
        put(values, "enable_thinking", enable_thinking);
        put(values, "thinking_budget", thinking_budget);
        return values;
    }

    private static void put(Map<String, Object> values, String name, JsonNode value) {
        if (value != null) {
            values.put(name, JSON.convertValue(value, Object.class));
        }
    }

    /** The servlet reads with Jackson, while provider adapters write with Gson. */
    static final class NativeValue extends TypeAdapter<JsonNode> {
        private static final Gson GSON = new GsonBuilder().serializeNulls().create();

        @Override
        public void write(JsonWriter out, JsonNode value) throws IOException {
            GSON.toJson(JsonParser.parseString(value.toString()), out);
        }

        @Override
        public JsonNode read(JsonReader in) throws IOException {
            return JSON.readTree(JsonParser.parseReader(in).toString());
        }
    }
}
