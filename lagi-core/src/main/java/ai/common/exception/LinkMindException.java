package ai.common.exception;

import ai.common.exception.code.CommonErrorCode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public abstract class LinkMindException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final ErrorCode errorCode;
    private final String safeMessage;
    private final Map<String, Object> metadata;

    protected LinkMindException(ErrorCode errorCode, String safeMessage, Throwable cause,
                                Map<String, Object> metadata) {
        super(safeMessage != null ? safeMessage : (errorCode != null ? errorCode.getDefaultMessage() : null), cause);
        this.errorCode = errorCode != null ? errorCode : CommonErrorCode.INTERNAL_ERROR;
        this.safeMessage = (safeMessage != null && !safeMessage.trim().isEmpty())
                ? safeMessage.trim()
                : this.errorCode.getDefaultMessage();
        this.metadata = metadata == null || metadata.isEmpty()
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(metadata));
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public String getSafeMessage() {
        return safeMessage;
    }

    public boolean isRetryable() {
        return errorCode.isRetryable();
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public ApiError toApiError(String requestId) {
        return ApiError.from(errorCode, safeMessage, requestId);
    }
}
