package ai.common.exception;

public interface ErrorCode {
    /** Stable, machine-readable upper-snake-case code, e.g. EMBEDDING_UPSTREAM_AUTH_FAILED. */
    String getCode();

    /** Standard HTTP status code to return to callers (4xx / 5xx). */
    int getHttpStatus();

    /** Protocol-level error category, e.g. invalid_request_error, authentication_error, upstream_error. */
    String getErrorType();

    /** Safe, redacted default message suitable for external API callers. */
    String getDefaultMessage();

    /** Indicates whether callers/SDKs/agents may safely retry this request. */
    boolean isRetryable();
}
