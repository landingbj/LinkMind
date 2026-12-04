package ai.servlet.error;

import ai.common.exception.ApiError;
import ai.common.exception.translator.CompositeExceptionTranslator;
import ai.servlet.error.renderer.AnthropicErrorRenderer;
import ai.servlet.error.renderer.LegacyRestfulErrorRenderer;
import ai.servlet.error.renderer.LinkMindNativeErrorRenderer;
import ai.servlet.error.renderer.McpJsonRpcErrorRenderer;
import ai.servlet.error.renderer.OpenAiErrorRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public class ApiErrorWriter {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorWriter.class);
    private static final ApiErrorWriter DEFAULT_INSTANCE = createDefault();

    private final ApiProtocolResolver protocolResolver;
    private final CompositeExceptionTranslator translator;
    private final List<ErrorResponseRenderer> renderers;
    private final ErrorResponseRenderer fallbackRenderer;

    public ApiErrorWriter(ApiProtocolResolver protocolResolver,
                          CompositeExceptionTranslator translator,
                          List<ErrorResponseRenderer> renderers,
                          ErrorResponseRenderer fallbackRenderer) {
        this.protocolResolver = protocolResolver;
        this.translator = translator;
        this.renderers = Collections.unmodifiableList(renderers);
        this.fallbackRenderer = fallbackRenderer;
    }
    public static ApiErrorWriter defaultInstance() {
        return DEFAULT_INSTANCE;
    }

    private static ApiErrorWriter createDefault() {
        LinkMindNativeErrorRenderer nativeRenderer = new LinkMindNativeErrorRenderer();
        return new ApiErrorWriter(
                new PathPrefixProtocolResolver(),
                CompositeExceptionTranslator.defaultChain(),
                Arrays.<ErrorResponseRenderer>asList(
                        new OpenAiErrorRenderer(),
                        new AnthropicErrorRenderer(),
                        new McpJsonRpcErrorRenderer(),
                        nativeRenderer,
                        new LegacyRestfulErrorRenderer()
                ),
                nativeRenderer
        );
    }

    /**
     * Translates {@code ex}, logs the full stack trace server-side correlated with requestId,
     * and writes a redacted protocol-native error response to {@code response}.
     */
    public void write(HttpServletRequest request, HttpServletResponse response, Throwable ex) throws IOException {
        String requestId = resolveOrGenerateRequestId(request);
        String uri = request != null ? request.getRequestURI() : "unknown";
        String method = request != null ? request.getMethod() : "UNKNOWN";

        ApiError apiError = translator.translate(ex, requestId);
        logFailure(method, uri, requestId, apiError, ex);

        ApiProtocol protocol = protocolResolver.resolve(request);
        ErrorResponseRenderer renderer = selectRenderer(protocol);
        renderer.render(response, apiError);
    }

    /**
     * Writes a protocol-native SSE error event when an error occurs after HTTP 200 streaming has started.
     */
    public void writeStreamError(HttpServletRequest request, PrintWriter writer, Throwable ex) {
        String requestId = resolveOrGenerateRequestId(request);
        String uri = request != null ? request.getRequestURI() : "unknown";
        String method = request != null ? request.getMethod() : "UNKNOWN";

        ApiError apiError = translator.translate(ex, requestId);
        logFailure(method, uri, requestId, apiError, ex);

        ApiProtocol protocol = protocolResolver.resolve(request);
        ErrorResponseRenderer renderer = selectRenderer(protocol);
        renderer.renderStreamError(writer, apiError);
    }
    /**
     * Directly writes an already constructed {@link ApiError} (for explicit 400/401/403/404 responses).
     */
    public void writeApiError(HttpServletRequest request, HttpServletResponse response, ApiError apiError)
            throws IOException {
        ApiProtocol protocol = protocolResolver.resolve(request);
        ErrorResponseRenderer renderer = selectRenderer(protocol);
        renderer.render(response, apiError);
    }

    private ErrorResponseRenderer selectRenderer(ApiProtocol protocol) {
        for (ErrorResponseRenderer renderer : renderers) {
            if (renderer.supports(protocol)) {
                return renderer;
            }
        }
        return fallbackRenderer;
    }

    private String resolveOrGenerateRequestId(HttpServletRequest request) {
        if (request != null) {
            Object attr = request.getAttribute(AbstractJsonErrorRenderer.HEADER_REQUEST_ID);
            if (attr instanceof String && !((String) attr).trim().isEmpty()) {
                return (String) attr;
            }
            String header = request.getHeader(AbstractJsonErrorRenderer.HEADER_REQUEST_ID);
            if (header != null && !header.trim().isEmpty() && header.length() <= 64) {
                request.setAttribute(AbstractJsonErrorRenderer.HEADER_REQUEST_ID, header.trim());
                return header.trim();
            }
        }
        String generated = "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        if (request != null) {
            request.setAttribute(AbstractJsonErrorRenderer.HEADER_REQUEST_ID, generated);
        }
        return generated;
    }

    private void logFailure(String method, String uri, String requestId, ApiError apiError, Throwable ex) {
        if (apiError.getHttpStatus() >= 500) {
            log.error("API error requestId={} method={} uri={} status={} code={}",
                    requestId, method, uri, apiError.getHttpStatus(), apiError.getCode(), ex);
        } else {
            log.warn("API client error requestId={} method={} uri={} status={} code={} message={}",
                    requestId, method, uri, apiError.getHttpStatus(), apiError.getCode(), apiError.getMessage());
        }
    }

}
