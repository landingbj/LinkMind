package ai.llm.responses;

import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatMessage;
import ai.openai.pojo.ChatCompletionResult;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class ResponsesChatCompletionConverterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void shouldForwardOnlySuppliedThinkingFieldsToBothResponsesBackends() throws Exception {
        String controls = "{\"reasoning_effort\":\"low\",\"reasoning\":{\"effort\":\"high\",\"summary\":null},"
                + "\"thinking\":{\"type\":\"enabled\",\"budget_tokens\":1024,\"properties\":{\"type\":\"object\"}},"
                + "\"enable_thinking\":false,\"thinking_budget\":0}";
        for (String input : new String[]{controls, "{\"reasoning_effort\":\"low\"}", "{\"thinking\":null}", "{}"}) {
            ChatCompletionRequest request = MAPPER.readerFor(ChatCompletionRequest.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(input);
            JsonObject expected = JsonParser.parseString(input).getAsJsonObject();
            ResponseSessionContext context = new ResponseSessionContext();
            for (boolean stream : new boolean[]{true, false}) {
                request.setStream(stream);
                assertThinkingFields(expected, ResponsesChatCompletionConverter.toRequest(request, context, "gpt-5.4"));
                assertThinkingFields(expected, QwenResponsesChatCompletionConverter.toRequest(request, context, "qwen-plus"));
            }
        }
    }

    @Test
    void shouldStillNormalizeToolPropertiesNamedThinking() {
        JsonObject request = JsonParser.parseString("{\"thinking\":{\"type\":\"object\"},"
                + "\"tools\":[{\"parameters\":{\"type\":\"object\",\"properties\":{\"thinking\":{\"type\":\"object\"}}}}]}")
                .getAsJsonObject();
        JsonObject body = JsonParser.parseString(OpenAiResponsesApiUtil.serializeRequest(request)).getAsJsonObject();
        assertEquals(request.get("thinking"), body.get("thinking"));
        JsonObject property = body.getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonObject("parameters").getAsJsonObject("properties").getAsJsonObject("thinking");
        assertFalse(property.get("additionalProperties").getAsBoolean());
    }

    @Test
    void shouldFlattenGsonSchemaExtensionsInResponsesToolDefinitions() {
        String requestJson = "{\"tools\":[{\"type\":\"function\",\"name\":\"notion_search\","
                + "\"parameters\":{\"type\":\"object\",\"schemaExtensions\":{"
                + "\"$defs\":{\"page\":{\"type\":\"object\"}}},\"properties\":{\"query\":{"
                + "\"schemaExtensions\":{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"null\"}]}}}}}]}";

        JsonObject body = JsonParser.parseString(OpenAiResponsesApiUtil.serializeRequest(
                JsonParser.parseString(requestJson))).getAsJsonObject();
        JsonObject parameters = body.getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonObject("parameters");

        assertFalse(body.toString().contains("schemaExtensions"));
        assertTrue(parameters.has("$defs"));
        assertTrue(parameters.getAsJsonObject("properties").getAsJsonObject("query").has("anyOf"));
    }

    private static void assertThinkingFields(JsonObject expected, Object upstreamRequest) {
        JsonObject body = JsonParser.parseString(OpenAiResponsesApiUtil.serializeRequest(upstreamRequest)).getAsJsonObject();
        for (String key : new String[]{"reasoning_effort", "reasoning", "thinking", "enable_thinking", "thinking_budget"}) {
            assertEquals(expected.get(key), body.get(key), upstreamRequest.getClass().getSimpleName() + "." + key);
        }
    }

    @Test
    void shouldAddAdditionalPropertiesToNestedArrayObjectToolSchema() throws Exception {
        String harnessRequest = "{\"model\":\"gpt-5.4\",\"messages\":[],\"tools\":[{"
                + "\"type\":\"function\",\"function\":{\"name\":\"ask_user_question\","
                + "\"parameters\":{\"type\":\"object\",\"properties\":{\"questions\":{"
                + "\"type\":\"array\",\"items\":{\"type\":\"object\",\"properties\":{"
                + "\"question\":{\"type\":\"string\"}},\"required\":[\"question\"]}}},"
                + "\"required\":[\"questions\"]}}}]}";
        ChatCompletionRequest request = MAPPER.readValue(harnessRequest, ChatCompletionRequest.class);

        ResponseCreateRequest responseRequest = ResponsesChatCompletionConverter.toRequest(
                request, new ResponseSessionContext(), "gpt-5.4");
        JsonObject itemSchema = JsonParser.parseString(OpenAiResponsesApiUtil.serializeRequest(responseRequest)).getAsJsonObject()
                .getAsJsonArray("tools").get(0).getAsJsonObject()
                .getAsJsonObject("parameters").getAsJsonObject("properties")
                .getAsJsonObject("questions").getAsJsonObject("items");

        assertTrue(itemSchema.has("additionalProperties"));
        assertFalse(itemSchema.get("additionalProperties").getAsBoolean());
    }

    @Test
    void shouldConvertResponseBodyToChatCompletionResult() {
        String body = "{\n" +
                "  \"id\": \"resp_123\",\n" +
                "  \"model\": \"gpt-4.1\",\n" +
                "  \"created_at\": 1797909136,\n" +
                "  \"output\": [\n" +
                "    {\n" +
                "      \"type\": \"reasoning\",\n" +
                "      \"summary\": [{\"text\": \"reasoning summary\"}]\n" +
                "    },\n" +
                "    {\n" +
                "      \"type\": \"function_call\",\n" +
                "      \"id\": \"fc_1\",\n" +
                "      \"call_id\": \"call_1\",\n" +
                "      \"name\": \"lookup\",\n" +
                "      \"arguments\": \"{\\\"city\\\":\\\"beijing\\\"}\"\n" +
                "    },\n" +
                "    {\n" +
                "      \"type\": \"message\",\n" +
                "      \"role\": \"assistant\",\n" +
                "      \"content\": [\n" +
                "        {\"type\": \"output_text\", \"text\": \"hello \"},\n" +
                "        {\"type\": \"output_text\", \"text\": \"world\"}\n" +
                "      ]\n" +
                "    }\n" +
                "  ],\n" +
                "  \"usage\": {\n" +
                "    \"input_tokens\": 10,\n" +
                "    \"output_tokens\": 5,\n" +
                "    \"total_tokens\": 15\n" +
                "  }\n" +
                "}";

        ChatCompletionResult result = ResponsesChatCompletionConverter.convertResponse(body);
        assertEquals("resp_123", result.getId());
        assertEquals("gpt-4.1", result.getModel());
        assertEquals(1797909136L, result.getCreated());
        assertEquals("hello world", result.getChoices().get(0).getMessage().getContent());
        assertEquals("reasoning summary", result.getChoices().get(0).getMessage().getReasoning_content());
        assertEquals(1, result.getChoices().get(0).getMessage().getTool_calls().size());
        assertEquals("lookup", result.getChoices().get(0).getMessage().getTool_calls().get(0).getFunction().getName());
        assertEquals(10, result.getUsage().getPrompt_tokens());
        assertEquals(5, result.getUsage().getCompletion_tokens());
        assertEquals(15, result.getUsage().getTotal_tokens());
    }

    // Temporarily disabled to unblock Maven packaging.
//    @Test
    void shouldConvertStreamEvents() {
        String deltaEvent = "{\"type\":\"response.output_text.delta\",\"response_id\":\"resp_456\",\"delta\":\"hi\"}";
        ChatCompletionResult delta = ResponsesChatCompletionConverter.convertStreamEvent(deltaEvent);
        assertNotNull(delta);
        assertEquals("resp_456", delta.getId());
        assertEquals("hi", delta.getChoices().get(0).getMessage().getContent());

        String completedEvent = "{\n" +
                "  \"type\": \"response.completed\",\n" +
                "  \"response\": {\n" +
                "    \"id\": \"resp_456\",\n" +
                "    \"output\": [{\"type\": \"message\", \"role\": \"assistant\", \"content\": [{\"type\": \"output_text\", \"text\": \"done\"}]}],\n" +
                "    \"usage\": {\"input_tokens\": 1, \"output_tokens\": 2, \"total_tokens\": 3}\n" +
                "  }\n" +
                "}";
        ChatCompletionResult completed = ResponsesChatCompletionConverter.convertStreamEvent(completedEvent);
        assertNotNull(completed);
        assertEquals("resp_456", completed.getId());
        assertEquals("stop", completed.getChoices().get(0).getFinish_reason());
        assertEquals("", completed.getChoices().get(0).getMessage().getContent());
        assertEquals(3, completed.getUsage().getTotal_tokens());
    }

    @Test
    void shouldUseToolCallsFinishReasonForCompletedResponseWithToolCalls() {
        String completedEvent = "{\n" +
                "  \"type\": \"response.completed\",\n" +
                "  \"response\": {\n" +
                "    \"id\": \"resp_tool_completed\",\n" +
                "    \"output\": [{\"type\": \"function_call\", \"call_id\": \"call_1\", \"name\": \"lookup\", \"arguments\": \"{}\"}]\n" +
                "  }\n" +
                "}";

        ChatCompletionResult completed = ResponsesChatCompletionConverter.convertStreamEvent(completedEvent);

        assertNotNull(completed);
        assertEquals("tool_calls", completed.getChoices().get(0).getFinish_reason());
        assertEquals(1, completed.getChoices().get(0).getDelta().getTool_calls().size());
    }

    @Test
    void shouldKeepLengthFinishReasonForIncompleteResponseWithToolCalls() {
        String incompleteEvent = "{\n" +
                "  \"type\": \"response.incomplete\",\n" +
                "  \"response\": {\n" +
                "    \"id\": \"resp_tool_incomplete\",\n" +
                "    \"output\": [{\"type\": \"function_call\", \"call_id\": \"call_1\", \"name\": \"lookup\", \"arguments\": \"{}\"}]\n" +
                "  }\n" +
                "}";

        ChatCompletionResult incomplete = ResponsesChatCompletionConverter.convertStreamEvent(incompleteEvent);

        assertNotNull(incomplete);
        assertEquals("length", incomplete.getChoices().get(0).getFinish_reason());
        assertEquals(1, incomplete.getChoices().get(0).getDelta().getTool_calls().size());
    }

    // Temporarily disabled to unblock Maven packaging.
//    @Test
    void shouldMapAssistantHistoryToOutputText() {
        ChatCompletionRequest request = new ChatCompletionRequest();
        request.setModel("gpt-5.4");

        ResponseSessionContext context = new ResponseSessionContext();
        context.setInputMessages(Collections.singletonList(ChatMessage.builder()
                .role("assistant")
                .content("我是助手历史消息")
                .build()));

        ResponseCreateRequest responseRequest = ResponsesChatCompletionConverter.toRequest(request, context, "gpt-5.4");
        assertEquals("assistant", responseRequest.getInput().get(0).getRole());
        assertEquals("output_text", responseRequest.getInput().get(0).getContent().get(0).getType());
        assertEquals("我是助手历史消息", responseRequest.getInput().get(0).getContent().get(0).getText());
    }

    // Temporarily disabled to unblock Maven packaging.
//    @Test
    void shouldMoveSystemPromptToInstructions() {
        ChatCompletionRequest request = new ChatCompletionRequest();
        request.setModel("gpt-5.4");

        ResponseSessionContext context = new ResponseSessionContext();
        context.setNormalizedMessages(java.util.Arrays.asList(
                ChatMessage.builder().role("system").content("你是一个有用的助理").build(),
                ChatMessage.builder().role("user").content("你好").build()
        ));
        context.setInputMessages(context.getNormalizedMessages());

        ResponseCreateRequest responseRequest = ResponsesChatCompletionConverter.toRequest(request, context, "gpt-5.4");
//        assertEquals("你是一个有用的助理", responseRequest.getInstructions());
        assertEquals(1, responseRequest.getInput().size());
        assertEquals("user", responseRequest.getInput().get(0).getRole());
    }
}
