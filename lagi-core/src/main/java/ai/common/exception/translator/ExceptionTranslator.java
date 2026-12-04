package ai.common.exception.translator;

import ai.common.exception.ApiError;

public interface ExceptionTranslator {

    /** Priority order; smaller value executes earlier in the chain. */
    int order();

    /** Returns true if this translator can handle the given exception. */
    boolean supports(Throwable ex);

    /** Converts the exception into a caller-safe {@link ApiError}. */
    ApiError translate(Throwable ex, String requestId);
}
