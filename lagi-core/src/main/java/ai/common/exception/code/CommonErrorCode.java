package ai.common.exception.code;

import ai.common.exception.ErrorCode;

public enum CommonErrorCode implements ErrorCode{
    INVALID_REQUEST("INVALID_REQUEST", 400, "invalid_request_error",
                            "Request parameters or payload are invalid.", false),

    INVALID_JSON("INVALID_JSON", 400, "invalid_request_error",
                         "Request body must be valid JSON.", false),

    CONTENT_SAFETY_BLOCKED("CONTENT_SAFETY_BLOCKED", 400, "invalid_request_error",
                                   "Request was blocked by the content safety policy.", false),

    RESOURCE_NOT_FOUND("RESOURCE_NOT_FOUND", 404, "not_found_error",
                               "Requested resource was not found.", false),

    METHOD_NOT_ALLOWED("METHOD_NOT_ALLOWED", 405, "invalid_request_error",
                               "HTTP method is not supported for this endpoint.", false),

    CONFLICT("CONFLICT", 409, "conflict_error",
                     "Request conflicts with the current resource state.", false),

    INTERNAL_ERROR("INTERNAL_ERROR", 500, "api_error",
                           "Internal server error. Please contact support with the requestId.", false);

    private final String code;
    private final int httpStatus;
    private final String errorType;
    private final String defaultMessage;
    private final boolean retryable;

    CommonErrorCode(String code, int httpStatus, String errorType, String defaultMessage, boolean retryable) {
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
