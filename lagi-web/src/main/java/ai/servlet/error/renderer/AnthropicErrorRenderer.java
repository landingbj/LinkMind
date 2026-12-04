package ai.servlet.error.renderer;

import ai.common.exception.ApiError;
import ai.servlet.error.AbstractJsonErrorRenderer;
import ai.servlet.error.ApiProtocol;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.Map;

public class AnthropicErrorRenderer extends AbstractJsonErrorRenderer {

    @Override
    public boolean supports(ApiProtocol protocol) {
        return protocol == ApiProtocol.ANTHROPIC;
    }

    @Override
    protected Object buildPayload(ApiError error) {
        Map<String, Object> errorObj = new LinkedHashMap<String, Object>();
        errorObj.put("type", error.getType());
        errorObj.put("message", error.getMessage());

        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("type", "error");
        root.put("error", errorObj);
        if (error.getRequestId() != null) {
            root.put("request_id", error.getRequestId());
        }
        return root;
    }

    @Override
    public void renderStreamError(PrintWriter writer, ApiError error) {
        if (writer == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(buildPayload(error));
            writer.print("event: error\n");
            writer.print("data: " + json + "\n\n");
            writer.flush();
        } catch (IOException ignored) {
            // Stream already broken.
        }
    }
}
