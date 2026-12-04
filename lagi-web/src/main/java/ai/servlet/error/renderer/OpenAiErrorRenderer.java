package ai.servlet.error.renderer;

import ai.common.exception.ApiError;
import ai.servlet.error.AbstractJsonErrorRenderer;
import ai.servlet.error.ApiProtocol;

import java.util.LinkedHashMap;
import java.util.Map;


public class OpenAiErrorRenderer extends AbstractJsonErrorRenderer {

    @Override
    public boolean supports(ApiProtocol protocol) {
        return protocol == ApiProtocol.OPENAI;
    }

    @Override
    protected Object buildPayload(ApiError error) {
        Map<String, Object> errorObj = new LinkedHashMap<String, Object>();
        errorObj.put("message", error.getMessage());
        errorObj.put("type", error.getType());
        errorObj.put("param", error.getParam());
        errorObj.put("code", error.getCode());

        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("error", errorObj);
        if (error.getRequestId() != null) {
            root.put("request_id", error.getRequestId());
        }
        return root;
    }
}
