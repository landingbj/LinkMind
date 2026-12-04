package ai.common.exception.code;

import ai.common.exception.ErrorCode;

public enum AuthErrorCode implements ErrorCode {

    USER_KEY_REQUIRED("USER_KEY_REQUIRED", 401, "authentication_error",
            "A local User Key is required.", false),

    USER_KEY_INVALID("USER_KEY_INVALID", 401, "authentication_error",
            "The provided User Key is invalid.", false),

    USER_KEY_REVOKED("USER_KEY_REVOKED", 403, "permission_error",
            "The provided User Key has been revoked.", false),

    ACCESS_DENIED("ACCESS_DENIED", 403, "permission_error",
            "Access denied for this resource.", false);

    private final String code;
    private final int httpStatus;
    private final String errorType;
    private final String defaultMessage;
    private final boolean retryable;

    AuthErrorCode(String code, int httpStatus, String errorType, String defaultMessage, boolean retryable) {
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
