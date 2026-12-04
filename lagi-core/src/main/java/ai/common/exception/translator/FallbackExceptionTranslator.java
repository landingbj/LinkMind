package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.CommonErrorCode;

/**
 * Terminal catch-all translator. Always produces a redacted HTTP 500 ApiError
 * so no unexpected exception class name, message, or stack trace can ever leak.
 */
public class FallbackExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean supports(Throwable ex) {
        return true;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        return ApiError.from(CommonErrorCode.INTERNAL_ERROR, null, requestId);
    }
}
