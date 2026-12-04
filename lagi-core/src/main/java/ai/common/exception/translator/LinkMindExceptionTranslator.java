package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.LinkMindException;

/**
 * Translates any {@link LinkMindException} (including compatible {@link ai.common.exception.RRException})
 * directly into an {@link ApiError}.
 */
public class LinkMindExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return 10;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex instanceof LinkMindException;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        LinkMindException lmEx = (LinkMindException) ex;
        return lmEx.toApiError(requestId);
    }
}
