package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.CommonErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.google.gson.JsonParseException;

/**
 * Translates malformed JSON bodies and invalid primitive parameters into HTTP 400.
 * Never exposes Jackson/Gson internal class names or field reflection details.
 */
public class InputParseExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return 40;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex instanceof JsonParseException
                || ex instanceof JsonProcessingException
                || ex instanceof NumberFormatException
                || ex instanceof IllegalArgumentException;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        if (ex instanceof JsonParseException || ex instanceof JsonProcessingException) {
            return ApiError.from(CommonErrorCode.INVALID_JSON, null, requestId);
        }
        if (ex instanceof NumberFormatException) {
            return ApiError.from(CommonErrorCode.INVALID_REQUEST,
                    "Numeric query or payload parameter has an invalid format.", requestId);
        }
        return ApiError.from(CommonErrorCode.INVALID_REQUEST,
                CommonErrorCode.INVALID_REQUEST.getDefaultMessage(), requestId);
    }
}
