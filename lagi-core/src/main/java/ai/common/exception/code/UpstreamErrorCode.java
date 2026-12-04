package ai.common.exception.code;

import ai.common.exception.ErrorCode;

public enum UpstreamErrorCode implements ErrorCode {
    EMBEDDING_UPSTREAM_AUTH_FAILED("EMBEDDING_UPSTREAM_AUTH_FAILED", 502, "upstream_authentication_error",
            "Upstream embedding provider authentication failed. Please check provider API key configuration.", false),

    LLM_UPSTREAM_AUTH_FAILED("LLM_UPSTREAM_AUTH_FAILED", 502, "upstream_authentication_error",
            "Upstream LLM provider authentication failed. Please check provider API key configuration.", false),

    UPSTREAM_RATE_LIMITED("UPSTREAM_RATE_LIMITED", 429, "rate_limit_error",
            "Upstream AI provider rate limit exceeded. Please retry later.", true),

    UPSTREAM_TIMEOUT("UPSTREAM_TIMEOUT", 504, "timeout_error",
            "Upstream AI provider request timed out. Please retry later.", true),

    UPSTREAM_BAD_RESPONSE("UPSTREAM_BAD_RESPONSE", 502, "upstream_error",
            "Upstream AI provider returned an unexpected error response.", true),

    NO_AVAILABLE_MODEL("NO_AVAILABLE_MODEL", 503, "service_unavailable_error",
            "No available AI model backend is currently ready.", true),

    STREAM_INTERRUPTED("STREAM_INTERRUPTED", 502, "upstream_error",
            "Upstream response stream was interrupted.", true);

    private final String code;
    private final int httpStatus;
    private final String errorType;
    private final String defaultMessage;
    private final boolean retryable;

    UpstreamErrorCode(String code, int httpStatus, String errorType, String defaultMessage, boolean retryable) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.errorType = errorType;
        this.defaultMessage = defaultMessage;
        this.retryable = retryable;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public int getHttpStatus() {
        return httpStatus;
    }

    @Override
    public String getErrorType() {
        return errorType;
    }

    @Override
    public String getDefaultMessage() {
        return defaultMessage;
    }

    @Override
    public boolean isRetryable() {
        return retryable;
    }
}
