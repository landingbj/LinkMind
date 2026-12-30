package ai.llm.adapter.impl;

import ai.common.exception.RRException;
import ai.config.ContextLoader;
import ai.config.GlobalConfigurations;
import ai.config.pojo.ModelFunctions;
import ai.llm.adapter.ILlmAdapter;
import ai.llm.service.CompletionsService;
import ai.llm.utils.LLMErrorConstants;
import ai.manager.AIManager;
import ai.utils.ApikeyUtil;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatMessage;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.utils.JsonUtils;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QwenAdapterThinkingTest {
    private final ObjectMapper mapper = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Test
    void forwardsExplicitFieldsUnchangedInDashScopeParameters() throws Exception {
        String fields = "{\"reasoning_effort\":\"high\",\"reasoning\":{\"effort\":\"low\"},"
                + "\"thinking\":{\"type\":\"enabled\",\"budget_tokens\":1024},"
                + "\"enable_thinking\":false,\"thinking_budget\":0}";
        ObjectNode expected = parameters("{}", false);
        expected.setAll((ObjectNode) mapper.readTree(fields));
        assertEquals(expected, parameters(fields, false));
    }

    @Test
    void doesNotInferOtherFieldsOrSupplyDefaultsForStreaming() throws Exception {
        ObjectNode expected = parameters("{}", true);
        for (String field : new String[]{"reasoning_effort", "reasoning", "thinking",
                "enable_thinking", "thinking_budget"}) {
            assertFalse(expected.has(field), field);
        }
        expected.put("enable_thinking", true);
        assertEquals(expected, parameters("{\"enable_thinking\":true}", true));
    }

    @Test
    void rejectsNullObjectMembersThatDashScopeWouldSilentlyDrop() {
        for (boolean stream : new boolean[]{false, true}) {
            assertInvalid("{\"reasoning\":null}", "reasoning", stream);
            assertInvalid("{\"reasoning\":{\"effort\":null}}", "reasoning", stream);
            assertInvalid("{\"thinking\":{\"items\":[{\"value\":null}]}}", "thinking", stream);
        }
    }

    @Test
    void preservesNullArrayElements() throws Exception {
        String fields = "{\"thinking\":{\"items\":[null,1]}}";
        assertEquals(mapper.readTree(fields).get("thinking"), parameters(fields, false).get("thinking"));
    }

    @Test
    void unsupportedParameterDoesNotInvalidateKeysOrFailOverToAnotherModel() throws Exception {
        GlobalConfigurations previous = ContextLoader.configuration;
        String caller = "test-thinking-parameter-caller";
        try {
            GlobalConfigurations config = new GlobalConfigurations();
            config.setFunctions(mapper.readValue("{\"chat\":{\"enable_policy\":true}}", ModelFunctions.class));
            ContextLoader.configuration = config;
            QwenAdapter qwen = new QwenAdapter();
            qwen.setModel("qwen-plus");
            qwen.setApiKeys(Arrays.asList("test-key-1", "test-key-2"));
            qwen.setKeyRoute("failover");
            AIManager<ILlmAdapter> manager = new AIManager<>();
            manager.register(qwen.getModel(), new ProxyLlmAdapter(qwen));
            CompletionsService service = new CompletionsService(manager);
            for (boolean stream : new boolean[]{false, true}) {
                ChatCompletionRequest request = mapper.readValue("{\"thinking\":null}", ChatCompletionRequest.class);
                request.setModel(qwen.getModel());
                request.setStream(stream);
                request.setApiKey(caller);
                request.setEnableHook(false);
                request.setMessages(Collections.singletonList(ChatMessage.builder().role("user").content("test").build()));
                RRException error = assertThrows(RRException.class, () -> {
                    if (stream) {
                        service.streamCompletions(request).blockingFirst();
                    } else {
                        service.completions(request);
                    }
                });
                assertEquals(400, LLMErrorConstants.toHttpStatus(error.getCode()));
                assertTrue(error.getMsg().contains("thinking"));
                assertFalse(ApikeyUtil.isInvalidApiKey(caller));
                assertEquals("test-key-1", request.getSelectedBackendApiKey());
            }
        } finally {
            ApikeyUtil.removeInvalidApiKey(caller);
            ContextLoader.configuration = previous;
        }
    }

    private void assertInvalid(String fields, String field, boolean stream) {
        RRException error = assertThrows(RRException.class, () -> parameters(fields, stream));
        assertEquals(LLMErrorConstants.INVALID_REQUEST_ERROR.intValue(), error.getCode());
        assertTrue(error.getMsg().contains(field));
        assertTrue(error.getMsg().contains("null"));
    }

    private ObjectNode parameters(String fields, boolean stream) throws Exception {
        ChatCompletionRequest request = mapper.readValue(fields, ChatCompletionRequest.class);
        request.setModel("qwen-plus");
        request.setStream(stream);
        request.setMessages(Collections.singletonList(ChatMessage.builder().role("user").content("test").build()));
        GenerationParam param = new QwenAdapter().convertRequest(request);
        // Match DashScope's final POST serialization in HalfDuplexRequest.
        return (ObjectNode) mapper.readTree(JsonUtils.toJson(param.getHttpBody())).get("parameters");
    }
}
