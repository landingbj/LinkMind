package ai.servlet.api;

import ai.llm.utils.LLMErrorConstants;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatCompletionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolCompatibilityServletTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Gson GSON = new Gson();
    private final ProtocolCompatibilityCodec codec = new ProtocolCompatibilityCodec();

    @Test
    void nonStreamingAnthropicErrorEmitsSingleValidJsonOnFlushThenClose() throws Exception {
        FakeResponse target = new FakeResponse();
        ChatCompletionRequest request = sampleRequest("claude-sonnet", false);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.ANTHROPIC,
                        request, codec, "key:lmk_invalid", false);

        wrapper.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        ChatCompletionResult internalError = LLMErrorConstants.errorResponse(
                request, LLMErrorConstants.INVALID_AUTHENTICATION_ERROR,
                "The local LinkMind API key is invalid or revoked.");
        PrintWriter out = wrapper.getWriter();
        out.print(GSON.toJson(internalError));
        out.flush();
        out.close();
        wrapper.finishIfPending();

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, target.status.get());
        assertEquals("application/json;charset=utf-8", target.contentType.get());
        assertTrue(target.closed.get());

        // Must parse as a single complete JSON document (no trailing duplicate JSON).
        JsonNode root = parseSingleJson(target.body());
        assertEquals("error", root.path("type").asText());
        assertEquals("authentication_error", root.path("error").path("type").asText());
        assertEquals("The local LinkMind API key is invalid or revoked.",
                root.path("error").path("message").asText());
    }

    @Test
    void nonStreamingResponsesErrorEmitsSingleValidJsonAndPreservesExplicitType() throws Exception {
        FakeResponse target = new FakeResponse();
        ChatCompletionRequest request = sampleRequest("gpt-5.4", false);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.RESPONSES,
                        request, codec, "key:sk-test", false);

        wrapper.setStatus(429);
        PrintWriter out = wrapper.getWriter();
        out.print("{\"error\":{\"type\":\"rate_limit_error\",\"message\":\"Too many requests\"}}");
        out.flush();
        out.close();
        wrapper.finishIfPending();

        assertEquals(429, target.status.get());
        assertEquals("application/json;charset=utf-8", target.contentType.get());
        assertTrue(target.closed.get());

        JsonNode root = parseSingleJson(target.body());
        assertEquals("rate_limit_error", root.path("error").path("type").asText());
        assertEquals("Too many requests", root.path("error").path("message").asText());
    }

    @Test
    void nonStreamingErrorWrittenWithoutCloseStillEmitsOnceViaFinishIfPending() throws Exception {
        FakeResponse target = new FakeResponse();
        ChatCompletionRequest request = sampleRequest("gpt-5.4", false);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.RESPONSES,
                        request, codec, "key:sk-test", false);

        wrapper.sendError(HttpServletResponse.SC_NOT_FOUND, "{\"error\":\"Model not found\"}");
        wrapper.getWriter().flush();
        wrapper.finishIfPending();
        wrapper.finishIfPending();

        assertEquals(HttpServletResponse.SC_NOT_FOUND, target.status.get());
        assertTrue(target.closed.get());

        JsonNode root = parseSingleJson(target.body());
        assertEquals("not_found_error", root.path("error").path("type").asText());
        assertEquals("Model not found", root.path("error").path("message").asText());
    }

    @Test
    void streamingPreFlightErrorReturnsSingleJsonErrorInsteadOfFakeSse() throws Exception {
        FakeResponse target = new FakeResponse();
        target.contentType.set("text/event-stream;charset=utf-8");
        ChatCompletionRequest request = sampleRequest("claude-sonnet", true);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.ANTHROPIC,
                        request, codec, "key:lmk_revoked", true);

        wrapper.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        ChatCompletionResult internalError = LLMErrorConstants.errorResponse(
                request, LLMErrorConstants.UNAUTHORIZED_CODE,
                "An API key is required by this LinkMind local node.");
        PrintWriter out = wrapper.getWriter();
        out.print("data: " + GSON.toJson(internalError) + "\n\n");
        out.flush();
        out.print("data: [DONE]\n\n");
        out.flush();
        out.close();
        wrapper.finishIfPending();

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, target.status.get());
        assertEquals("application/json;charset=utf-8", target.contentType.get());
        assertTrue(target.closed.get());

        JsonNode root = parseSingleJson(target.body());
        assertEquals("error", root.path("type").asText());
        assertEquals("authentication_error", root.path("error").path("type").asText());
        assertEquals("An API key is required by this LinkMind local node.",
                root.path("error").path("message").asText());
    }

    @Test
    void nonStreamingSuccessEmitsSingleProtocolResponse() throws Exception {
        FakeResponse target = new FakeResponse();
        ChatCompletionRequest request = sampleRequest("claude-sonnet", false);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.ANTHROPIC,
                        request, codec, "key:sk-ok", false);

        PrintWriter out = wrapper.getWriter();
        out.print("{\"id\":\"chatcmpl-1\",\"model\":\"claude-sonnet\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":\"hello\"},\"finish_reason\":\"stop\"}]}");
        out.flush();
        out.close();
        wrapper.finishIfPending();

        assertEquals(HttpServletResponse.SC_OK, target.status.get());
        assertEquals("application/json;charset=utf-8", target.contentType.get());
        JsonNode root = parseSingleJson(target.body());
        assertEquals("message", root.path("type").asText());
        assertEquals("hello", root.path("content").get(0).path("text").asText());
    }

    @Test
    void streamingSuccessEmitsAnthropicSseEventsAndClosesCleanly() throws Exception {
        FakeResponse target = new FakeResponse();
        target.contentType.set("text/event-stream;charset=utf-8");
        ChatCompletionRequest request = sampleRequest("claude-sonnet", true);
        ProtocolCompatibilityServlet.ProtocolResponseWrapper wrapper =
                new ProtocolCompatibilityServlet.ProtocolResponseWrapper(
                        target.proxy(), ProtocolCompatibilityCodec.Protocol.ANTHROPIC,
                        request, codec, "key:sk-ok", true);

        PrintWriter out = wrapper.getWriter();
        out.print("data: {\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}\n\n");
        out.flush();
        out.print("data: [DONE]\n\n");
        out.flush();
        out.close();

        assertEquals(HttpServletResponse.SC_OK, target.status.get());
        assertEquals("text/event-stream;charset=utf-8", target.contentType.get());
        assertTrue(target.closed.get());
        assertTrue(target.body().contains("event: message_start"));
        assertTrue(target.body().contains("event: content_block_delta"));
        assertTrue(target.body().contains("event: message_stop"));
    }

    private static ChatCompletionRequest sampleRequest(String model, boolean stream) {
        ChatCompletionRequest request = new ChatCompletionRequest();
        request.setModel(model);
        request.setStream(stream);
        return request;
    }

    /** Fails if the output contains concatenated duplicate JSON objects. */
    private static JsonNode parseSingleJson(String payload) throws IOException {
        com.fasterxml.jackson.core.JsonParser parser = MAPPER.getFactory().createParser(payload);
        JsonNode first = MAPPER.readTree(parser);
        assertEquals(null, parser.nextToken(), "Expected a single JSON value, got: " + payload);
        return first;
    }

    private static final class FakeResponse {
        private final StringWriter buffer = new StringWriter();
        private final AtomicInteger status = new AtomicInteger(HttpServletResponse.SC_OK);
        private final AtomicReference<String> contentType = new AtomicReference<String>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final PrintWriter writer = new PrintWriter(buffer) {
            @Override
            public void close() {
                closed.set(true);
                super.close();
            }
        };

        private HttpServletResponse proxy() {
            return (HttpServletResponse) Proxy.newProxyInstance(
                    HttpServletResponse.class.getClassLoader(),
                    new Class<?>[]{HttpServletResponse.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("getWriter".equals(name)) {
                            return writer;
                        }
                        if ("setStatus".equals(name) || "sendError".equals(name)) {
                            status.set((Integer) args[0]);
                            return null;
                        }
                        if ("getStatus".equals(name)) {
                            return status.get();
                        }
                        if ("setContentType".equals(name)) {
                            contentType.set((String) args[0]);
                            return null;
                        }
                        if ("getContentType".equals(name)) {
                            return contentType.get();
                        }
                        if ("setHeader".equals(name) || "addHeader".equals(name)) {
                            return null;
                        }
                        return method.getReturnType().isPrimitive() ? defaultPrimitive(method.getReturnType()) : null;
                    });
        }

        private String body() {
            return buffer.toString();
        }

        private static Object defaultPrimitive(Class<?> type) {
            if (type == boolean.class) {
                return false;
            }
            if (type == int.class) {
                return 0;
            }
            if (type == long.class) {
                return 0L;
            }
            return null;
        }
    }
}
