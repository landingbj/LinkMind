package ai.servlet.error;

public enum ApiProtocol {
    OPENAI,

    /** Anthropic Messages API (/v1/messages, /messages). */
    ANTHROPIC,

    /** Model Context Protocol JSON-RPC 2.0 endpoints (/mcp/*). */
    MCP_JSONRPC,

    /** LinkMind native REST endpoints (/v1/vector/*, /v1/integration/*, /v1/asr, /v1/tts, /doc/*, /credit/*, etc.). */
    LINKMIND_NATIVE,

    /** Legacy RestfulServlet WebUI endpoints (/ocr/*, /pdf/*, /preference/*, /fence/*, /filterConfig/*, /info/*, /skill/*). */
    LEGACY_RESTFUL
}
