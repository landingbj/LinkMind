package ai.llm.adapter.impl;

import ai.llm.pojo.EnhanceChatCompletionRequest;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatCompletionResult;
import cn.hutool.core.bean.BeanUtil;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ThinkingParametersTest {
    private static final ObjectMapper JSON = new ObjectMapper()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Test
    void forwardsNativeFieldsWithoutAliasesOrDefaultsInBothModes() throws Exception {
        AtomicReference<JsonNode> captured = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            JsonNode request = JSON.readTree(exchange.getRequestBody());
            captured.set(request);
            boolean stream = request.path("stream").asBoolean();
            String response = stream
                    ? "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"
                    : "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}";
            byte[] body = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", stream ? "text/event-stream" : "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            OpenAIStandardAdapter adapter = new OpenAIStandardAdapter();
            adapter.setApiKey("test-key");
            adapter.setApiAddress("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions");
            for (boolean stream : new boolean[]{false, true}) {
                for (String fields : new String[]{
                        "{\"reasoning_effort\":\"high\"}",
                        "{\"reasoning\":{\"effort\":\"low\",\"exclude\":false}}",
                        "{\"thinking\":{\"type\":\"disabled\"}}",
                        "{\"enable_thinking\":false}",
                        "{\"thinking_budget\":1024}",
                        "{\"enable_thinking\":true,\"thinking_budget\":0}",
                        "{\"chat_template_kwargs\":{\"enable_thinking\":false}}",
                        "{\"reasoning\":null,\"thinking\":{\"enabled\":false,\"other\":null}}",
                        "{\"reasoning_effort\":\"high\",\"reasoning\":{\"effort\":\"low\"},"
                                + "\"thinking\":{\"type\":\"enabled\"},\"enable_thinking\":false,\"thinking_budget\":8192}",
                        "{}"}) {
                    ObjectNode input = (ObjectNode) JSON.readTree(fields);
                    input.put("model", "test").put("stream", stream).put("unknown_control", true);
                    input.putArray("messages").addObject().put("role", "user").put("content", "ping");
                    ChatCompletionRequest parsed = JSON.readValue(input.toString(), ChatCompletionRequest.class);
                    EnhanceChatCompletionRequest request = new EnhanceChatCompletionRequest();
                    BeanUtil.copyProperties(parsed, request);
                    captured.set(null);
                    if (stream) {
                        ChatCompletionResult first = adapter.streamCompletions(request)
                                .timeout(5, TimeUnit.SECONDS).blockingFirst();
                        assertEquals("ok", first.getChoices().get(0).getDelta().getContent());
                    } else {
                        assertEquals("ok", adapter.completions(request).getChoices().get(0).getMessage().getContent());
                    }
                    JsonNode actual = captured.get();
                    assertNotNull(actual);
                    assertFalse(actual.has("unknown_control"));
                    for (String name : new String[]{"reasoning_effort", "reasoning", "thinking",
                            "enable_thinking", "thinking_budget", "chat_template_kwargs", "stream"}) {
                        assertEquals(input.get(name), actual.get(name), name + " stream=" + stream + " " + fields);
                    }
                }
            }
        } finally {
            server.stop(0);
        }
    }
}
