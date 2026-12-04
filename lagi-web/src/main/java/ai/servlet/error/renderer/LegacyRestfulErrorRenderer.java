package ai.servlet.error.renderer;

import ai.common.exception.ApiError;
import ai.servlet.error.AbstractJsonErrorRenderer;
import ai.servlet.error.ApiProtocol;

import java.util.LinkedHashMap;
import java.util.Map;

public class LegacyRestfulErrorRenderer extends AbstractJsonErrorRenderer {
    @Override
    public boolean supports(ApiProtocol protocol) {
        return protocol == ApiProtocol.LEGACY_RESTFUL;
    }

    @Override
    protected int resolveHttpStatus(ApiError error) {
        // Legacy WebUI AJAX handlers read JSON payload from HTTP 200 responses.
        return 200;
    }

    @Override
    protected Object buildPayload(ApiError error) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("code", error.getHttpStatus());
        root.put("message", "failed");
        root.put("errorMsg", error.getMessage());
        if (error.getRequestId() != null) {
            root.put("requestId", error.getRequestId());
        }
        return root;
    }

}
