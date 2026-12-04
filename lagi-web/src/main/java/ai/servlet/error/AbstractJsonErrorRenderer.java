package ai.servlet.error;

import ai.common.exception.ApiError;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

public abstract class AbstractJsonErrorRenderer implements ErrorResponseRenderer {

    public static final String HEADER_REQUEST_ID = "X-Request-Id";
    public static final String HEADER_ERROR_CODE = "X-LinkMind-Error-Code";

    protected final ObjectMapper objectMapper;

    protected AbstractJsonErrorRenderer() {
        this(createDefaultMapper());
    }

    protected AbstractJsonErrorRenderer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public final void render(HttpServletResponse response, ApiError error) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        response.setStatus(resolveHttpStatus(error));
        writeCommonHeaders(response, error);

        Object payload = buildPayload(error);
        PrintWriter writer = response.getWriter();
        writer.print(objectMapper.writeValueAsString(payload));
        writer.flush();
    }

    @Override
    public void renderStreamError(PrintWriter writer, ApiError error) {
        if (writer == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(buildPayload(error));
            writer.print("data: " + json + "\n\n");
            writer.print("data: [DONE]\n\n");
            writer.flush();
        } catch (IOException ignored) {
            // Stream already broken; avoid secondary exceptions while closing.
        }
    }

    protected int resolveHttpStatus(ApiError error) {
        int status = error.getHttpStatus();
        return (status >= 400 && status < 600) ? status : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    }

    protected void writeCommonHeaders(HttpServletResponse response, ApiError error) {
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        if (error.getRequestId() != null) {
            response.setHeader(HEADER_REQUEST_ID, error.getRequestId());
        }
        if (error.getCode() != null) {
            response.setHeader(HEADER_ERROR_CODE, error.getCode());
        }
    }

    /** Subclasses construct the protocol-specific JSON structure. */
    protected abstract Object buildPayload(ApiError error);

    private static ObjectMapper createDefaultMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        return mapper;
    }
}
