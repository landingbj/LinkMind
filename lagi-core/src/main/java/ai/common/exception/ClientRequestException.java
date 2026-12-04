package ai.common.exception;

import ai.common.exception.code.CommonErrorCode;
import java.util.Collections;

public class ClientRequestException extends LinkMindException{
    private static final long serialVersionUID = 1L;

    private final String param;

    public ClientRequestException(ErrorCode errorCode, String safeMessage, String param, Throwable cause) {
        super(errorCode, safeMessage, cause,
                param == null ? null : Collections.<String, Object>singletonMap("param", param));
        this.param = param;
    }

    public static ClientRequestException invalidParam(String param, String safeMessage) {
        return new ClientRequestException(CommonErrorCode.INVALID_REQUEST, safeMessage, param, null);
    }

    public static ClientRequestException invalidJson(Throwable cause) {
        return new ClientRequestException(CommonErrorCode.INVALID_JSON,
                CommonErrorCode.INVALID_JSON.getDefaultMessage(), null, cause);
    }

    public static ClientRequestException notFound(String safeMessage) {
        return new ClientRequestException(CommonErrorCode.RESOURCE_NOT_FOUND, safeMessage, null, null);
    }

    public String getParam() {
        return param;
    }

    @Override
    public ApiError toApiError(String requestId) {
        return ApiError.from(getErrorCode(), getSafeMessage(), requestId, param);
    }
}
