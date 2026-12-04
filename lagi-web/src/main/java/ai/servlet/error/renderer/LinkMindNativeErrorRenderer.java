package ai.servlet.error.renderer;

import ai.common.exception.ApiError;
import ai.servlet.error.AbstractJsonErrorRenderer;
import ai.servlet.error.ApiProtocol;

import java.util.LinkedHashMap;
import java.util.Map;

public class LinkMindNativeErrorRenderer extends AbstractJsonErrorRenderer {
    @Override
    public boolean supports(ApiProtocol protocol) {
        return protocol == ApiProtocol.LINKMIND_NATIVE;
    }

    @Override
    protected Object buildPayload(ApiError error) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("status", "failed");
        root.put("code", error.getCode());
        root.put("msg", error.getMessage());
        root.put("retryable", error.isRetryable());
        if (error.getRequestId() != null) {
            root.put("requestId", error.getRequestId());
        }
        return root;
    }
}
