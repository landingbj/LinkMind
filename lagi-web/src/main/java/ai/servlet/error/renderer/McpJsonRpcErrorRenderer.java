package ai.servlet.error.renderer;

import ai.common.exception.ApiError;
import ai.servlet.error.AbstractJsonErrorRenderer;
import ai.servlet.error.ApiProtocol;

import java.util.LinkedHashMap;
import java.util.Map;

public class McpJsonRpcErrorRenderer extends AbstractJsonErrorRenderer {

    private static final int JSONRPC_INVALID_REQUEST = -32600;
    private static final int JSONRPC_SESSION_NOT_FOUND = -32001;
    private static final int JSONRPC_INTERNAL_ERROR = -32603;

    @Override
    public boolean supports(ApiProtocol protocol) {
        return protocol == ApiProtocol.MCP_JSONRPC;
    }

    @Override
    protected Object buildPayload(ApiError error) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        if (error.getRequestId() != null) {
            data.put("requestId", error.getRequestId());
        }
        if (error.getCode() != null) {
            data.put("errorCode", error.getCode());
        }

        Map<String, Object> errorObj = new LinkedHashMap<String, Object>();
        errorObj.put("code", mapJsonRpcCode(error.getHttpStatus()));
        errorObj.put("message", error.getMessage());
        if (!data.isEmpty()) {
            errorObj.put("data", data);
        }

        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("jsonrpc", "2.0");
        root.put("id", null);
        root.put("error", errorObj);
        return root;
    }

    private int mapJsonRpcCode(int httpStatus) {
        if (httpStatus == 400) {
            return JSONRPC_INVALID_REQUEST;
        }
        if (httpStatus == 404) {
            return JSONRPC_SESSION_NOT_FOUND;
        }
        return JSONRPC_INTERNAL_ERROR;
    }
}
