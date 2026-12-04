package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.UpstreamErrorCode;
import com.baidubce.qianfan.model.exception.AuthException;
import com.baidubce.qianfan.model.exception.QianfanException;
import com.baidubce.qianfan.model.exception.RequestException;

/**
 * Translates Baidu Qianfan SDK exceptions (e.g. from ErnieEmbeddings) into safe {@link ApiError}.
 */
public class QianfanExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return 30;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex instanceof QianfanException;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        if (ex instanceof AuthException) {
            return ApiError.from(UpstreamErrorCode.EMBEDDING_UPSTREAM_AUTH_FAILED,
                    "Upstream Qianfan provider authentication failed. Please check API key and secret key.",
                    requestId);
        }
        if (ex instanceof RequestException) {
            return ApiError.from(UpstreamErrorCode.UPSTREAM_BAD_RESPONSE,
                    "Failed to communicate with upstream Qianfan service.", requestId);
        }
        return ApiError.from(UpstreamErrorCode.UPSTREAM_BAD_RESPONSE, null, requestId);
    }
}
