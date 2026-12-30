package ai.llm.adapter.impl;

import ai.openai.pojo.ChatCompletionRequest;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaudeAdapterTest {
    @Test
    void shouldForwardOnlySuppliedThinkingFieldsToMessages() throws Exception {
        String controls = "{\"reasoning_effort\":\"low\",\"reasoning\":{\"effort\":\"high\",\"summary\":null},"
                + "\"thinking\":{\"type\":\"enabled\",\"budget_tokens\":1024},"
                + "\"enable_thinking\":false,\"thinking_budget\":0}";
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        ClaudeAdapter adapter = new ClaudeAdapter();
        for (String input : new String[]{controls, "{\"thinking\":{\"type\":\"disabled\"}}", "{\"reasoning\":null}", "{}"}) {
            ChatCompletionRequest request = mapper.readValue(input, ChatCompletionRequest.class);
            request.setMessages(Collections.emptyList());
            JsonObject expected = JsonParser.parseString(input).getAsJsonObject();
            for (boolean stream : new boolean[]{true, false}) {
                request.setStream(stream);
                String json = new Gson().toJson(adapter.convertRequest(request));
                JsonObject body = JsonParser.parseString(json).getAsJsonObject();
                for (String key : new String[]{"reasoning_effort", "reasoning", "thinking", "enable_thinking", "thinking_budget"}) {
                    assertEquals(expected.get(key), body.get(key), key);
                }
            }
        }
    }
}
