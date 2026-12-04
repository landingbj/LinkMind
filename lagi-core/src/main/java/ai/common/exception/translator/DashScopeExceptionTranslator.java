package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.CommonErrorCode;
import ai.common.exception.code.UpstreamErrorCode;
import com.alibaba.dashscope.common.Status;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;

import java.util.Locale;

/**
 * Translates Alibaba DashScope SDK exceptions (from QwenEmbeddings and QwenAdapter)
 * into redacted {@link ApiError} responses.
 * Explicitly maps DashScope 401/403 InvalidApiKey to HTTP 502 Bad Gateway.
 */
public class DashScopeExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return 20;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex instanceof ApiException
                || ex instanceof NoApiKeyException
                || ex instanceof InputRequiredException;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        if (ex instanceof NoApiKeyException) {
            return ApiError.from(UpstreamErrorCode.EMBEDDING_UPSTREAM_AUTH_FAILED,
                    "DashScope API key is not configured.", requestId);
        }
        if (ex instanceof InputRequiredException) {
            return ApiError.from(CommonErrorCode.INVALID_REQUEST,
                    "Required input parameter is missing for upstream model request.", requestId);
        }

        ApiException apiEx = (ApiException) ex;
        Status status = apiEx.getStatus();
        int upstreamCode = status != null ? status.getStatusCode() : 502;
        String rawMsg = status != null ? status.getMessage() : apiEx.getMessage();

        if (isContentSafetyBlocked(rawMsg)) {
            return ApiError.from(CommonErrorCode.CONTENT_SAFETY_BLOCKED, null, requestId);
        }
        if (upstreamCode == 401 || upstreamCode == 403) {
            return ApiError.from(UpstreamErrorCode.EMBEDDING_UPSTREAM_AUTH_FAILED, null, requestId);
        }
        if (upstreamCode == 429) {
            return ApiError.from(UpstreamErrorCode.UPSTREAM_RATE_LIMITED, null, requestId);
        }
        if (upstreamCode == 408 || upstreamCode == 504) {
            return ApiError.from(UpstreamErrorCode.UPSTREAM_TIMEOUT, null, requestId);
        }
        if (upstreamCode == 400) {
            return ApiError.from(CommonErrorCode.INVALID_REQUEST,
                    "Upstream model rejected the request parameters.", requestId);
        }
        return ApiError.from(UpstreamErrorCode.UPSTREAM_BAD_RESPONSE, null, requestId);
    }

    private boolean isContentSafetyBlocked(String msg) {
        if (msg == null) {
            return false;
        }
        String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("datainspectionfailed")
                || lower.contains("data_inspection_failed")
                || lower.contains("safety system")
                || lower.contains("suspected sensitive");
    }
}
