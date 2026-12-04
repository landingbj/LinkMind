package ai.common.exception;

public final class ApiError {
    private final int httpStatus;
    private final String code;
    private final String type;
    private final String message;
    private final boolean retryable;
    private final String requestId;
    private final String param;

    private ApiError(Builder builder) {
        this.httpStatus = builder.httpStatus;
        this.code = builder.code;
        this.type = builder.type;
        this.message = builder.message;
        this.retryable = builder.retryable;
        this.requestId = builder.requestId;
        this.param = builder.param;
    }
    public static ApiError from(ErrorCode errorCode, String safeMessage, String requestId) {
        return from(errorCode, safeMessage, requestId, null);
    }

    public static ApiError from(ErrorCode errorCode, String safeMessage, String requestId, String param) {
        String msg = (safeMessage != null && !safeMessage.trim().isEmpty())
                ? safeMessage.trim()
                : errorCode.getDefaultMessage();
        return builder()
                .httpStatus(errorCode.getHttpStatus())
                .code(errorCode.getCode())
                .type(errorCode.getErrorType())
                .message(msg)
                .retryable(errorCode.isRetryable())
                .requestId(requestId)
                .param(param)
                .build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getCode() {
        return code;
    }

    public String getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getParam() {
        return param;
    }

    public static final class Builder {
        private int httpStatus = 500;
        private String code = "INTERNAL_ERROR";
        private String type = "api_error";
        private String message = "Internal server error";
        private boolean retryable = false;
        private String requestId;
        private String param;

        public Builder httpStatus(int httpStatus) {
            this.httpStatus = httpStatus;
            return this;
        }

        public Builder code(String code) {
            this.code = code;
            return this;
        }

        public Builder type(String type) {
            this.type = type;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder retryable(boolean retryable) {
            this.retryable = retryable;
            return this;
        }

        public Builder requestId(String requestId) {
            this.requestId = requestId;
            return this;
        }

        public Builder param(String param) {
            this.param = param;
            return this;
        }

        public ApiError build() {
            return new ApiError(this);
        }
    }
}
