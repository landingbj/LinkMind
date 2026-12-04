package ai.servlet.error;

import javax.servlet.http.HttpServletRequest;

public class PathPrefixProtocolResolver implements ApiProtocolResolver{
    @Override
    public ApiProtocol resolve(HttpServletRequest request) {
        String path = normalizePath(request);

        // 1. Anthropic Messages
        if ("/v1/messages".equals(path) || "/messages".equals(path)) {
            return ApiProtocol.ANTHROPIC;
        }

        // 2. MCP JSON-RPC 2.0
        if (path.startsWith("/mcp/") || "/mcp".equals(path)) {
            return ApiProtocol.MCP_JSONRPC;
        }

        // 3. OpenAI-compatible public AI protocol endpoints
        if ("/v1/chat/completions".equals(path)
                || "/chat/completions".equals(path)
                || "/v1/responses".equals(path)
                || "/responses".equals(path)
                || "/v1/embeddings".equals(path)
                || "/embeddings".equals(path)
                || "/v1/models".equals(path)
                || "/models".equals(path)
                || "/v1/images/generations".equals(path)
                || "/v1/rerank".equals(path)
                || "/rerank".equals(path)) {
            return ApiProtocol.OPENAI;
        }

        // 4. Legacy WebUI RestfulServlet endpoints
        if (path.startsWith("/ocr/")
                || path.startsWith("/pdf/")
                || path.startsWith("/preference/")
                || path.startsWith("/fence/")
                || path.startsWith("/filterConfig/")
                || path.startsWith("/info/")
                || path.startsWith("/skill/")) {
            return ApiProtocol.LEGACY_RESTFUL;
        }

        // 5. Default: LinkMind native REST standard (/v1/vector/*, /v1/integration/*, /doc/*, /sql/*, /credit/*, etc.)
        return ApiProtocol.LINKMIND_NATIVE;
    }
    private String normalizePath(HttpServletRequest request) {
        if (request == null || request.getRequestURI() == null) {
            return "";
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        return uri;
    }
}
