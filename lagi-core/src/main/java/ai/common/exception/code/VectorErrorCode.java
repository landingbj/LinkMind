package ai.common.exception.code;

import ai.common.exception.ErrorCode;

public enum VectorErrorCode implements ErrorCode {
    VECTOR_STORE_UNAVAILABLE("VECTOR_STORE_UNAVAILABLE", 503, "dependency_unavailable_error",
            "Vector store service is temporarily unavailable.", true),

    COLLECTION_NOT_FOUND("COLLECTION_NOT_FOUND", 404, "not_found_error",
            "Requested vector collection was not found.", false),

    EMBEDDING_DIMENSION_MISMATCH("EMBEDDING_DIMENSION_MISMATCH", 400, "invalid_request_error",
            "Embedding vector dimension does not match the target collection.", false),

    LOCAL_DATABASE_UNAVAILABLE("LOCAL_DATABASE_UNAVAILABLE", 503, "dependency_unavailable_error",
            "Local LinkMind storage is temporarily unavailable.", true);

    private final String code;
    private final int httpStatus;
    private final String errorType;
    private final String defaultMessage;
    private final boolean retryable;

    VectorErrorCode(String code, int httpStatus, String errorType, String defaultMessage, boolean retryable) {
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
