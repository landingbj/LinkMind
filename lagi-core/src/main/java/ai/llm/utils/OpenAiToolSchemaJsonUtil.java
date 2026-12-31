package ai.llm.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Helpers for preserving arbitrary JSON Schema keys at Gson transport boundaries. */
public final class OpenAiToolSchemaJsonUtil {
    private OpenAiToolSchemaJsonUtil() {
    }

    /**
     * Gson does not honor Jackson's {@code @JsonAnyGetter}. The internal POJOs
     * therefore serialize unknown schema keys under {@code schemaExtensions};
     * flatten those maps back into their JSON Schema objects before sending.
     */
    public static void flattenGsonSchemaExtensions(JsonNode request) {
        flattenJacksonNode(request);
    }

    /** Gson serializer counterpart for request paths already represented as Gson trees. */
    public static void flattenGsonSchemaExtensions(JsonElement request) {
        flattenGsonElement(request);
    }

    private static void flattenJacksonNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                flattenJacksonNode(child);
            }
            return;
        }
        if (!(node instanceof ObjectNode)) {
            return;
        }
        ObjectNode object = (ObjectNode) node;
        JsonNode extensions = object.remove("schemaExtensions");
        if (extensions != null && extensions.isObject()) {
            extensions.fields().forEachRemaining(entry -> {
                if (!object.has(entry.getKey())) {
                    object.set(entry.getKey(), entry.getValue());
                }
            });
        }
        object.elements().forEachRemaining(OpenAiToolSchemaJsonUtil::flattenJacksonNode);
    }

    private static void flattenGsonElement(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement child : array) {
                flattenGsonElement(child);
            }
            return;
        }
        if (!element.isJsonObject()) {
            return;
        }
        JsonObject object = element.getAsJsonObject();
        JsonElement extensionElement = object.remove("schemaExtensions");
        if (extensionElement != null && extensionElement.isJsonObject()) {
            for (java.util.Map.Entry<String, JsonElement> entry : extensionElement.getAsJsonObject().entrySet()) {
                if (!object.has(entry.getKey())) {
                    object.add(entry.getKey(), entry.getValue());
                }
            }
        }
        for (JsonElement child : object.asMap().values()) {
            flattenGsonElement(child);
        }
    }
}
