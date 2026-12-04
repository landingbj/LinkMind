package ai.common.exception;

import ai.common.exception.code.UpstreamErrorCode;

import java.util.LinkedHashMap;
import java.util.Map;

public class UpstreamProviderException extends LinkMindException{
    private static final long serialVersionUID = 1L;

    private final String provider;
    private final int upstreamHttpStatus;

    public UpstreamProviderException(ErrorCode errorCode, String provider, int upstreamHttpStatus,
                                     String safeMessage, Throwable cause) {
        super(errorCode, safeMessage, cause, buildMetadata(provider, upstreamHttpStatus));
        this.provider = provider;
        this.upstreamHttpStatus = upstreamHttpStatus;
    }

    public static UpstreamProviderException embeddingAuthFailed(String provider, int upstreamStatus, Throwable cause) {
        return new UpstreamProviderException(
                UpstreamErrorCode.EMBEDDING_UPSTREAM_AUTH_FAILED,
                provider,
                upstreamStatus,
                UpstreamErrorCode.EMBEDDING_UPSTREAM_AUTH_FAILED.getDefaultMessage(),
                cause
        );
    }

    public static UpstreamProviderException llmAuthFailed(String provider, int upstreamStatus, Throwable cause) {
        return new UpstreamProviderException(
                UpstreamErrorCode.LLM_UPSTREAM_AUTH_FAILED,
                provider,
                upstreamStatus,
                UpstreamErrorCode.LLM_UPSTREAM_AUTH_FAILED.getDefaultMessage(),
                cause
        );
    }

    public static UpstreamProviderException rateLimited(String provider, Throwable cause) {
        return new UpstreamProviderException(
                UpstreamErrorCode.UPSTREAM_RATE_LIMITED,
                provider,
                429,
                UpstreamErrorCode.UPSTREAM_RATE_LIMITED.getDefaultMessage(),
                cause
        );
    }

    public static UpstreamProviderException timeout(String provider, Throwable cause) {
        return new UpstreamProviderException(
                UpstreamErrorCode.UPSTREAM_TIMEOUT,
                provider,
                504,
                UpstreamErrorCode.UPSTREAM_TIMEOUT.getDefaultMessage(),
                cause
        );
    }

    public static UpstreamProviderException badResponse(String provider, int upstreamStatus, Throwable cause) {
        return new UpstreamProviderException(
                UpstreamErrorCode.UPSTREAM_BAD_RESPONSE,
                provider,
                upstreamStatus,
                UpstreamErrorCode.UPSTREAM_BAD_RESPONSE.getDefaultMessage(),
                cause
        );
    }

    public String getProvider() {
        return provider;
    }

    public int getUpstreamHttpStatus() {
        return upstreamHttpStatus;
    }

    private static Map<String, Object> buildMetadata(String provider, int upstreamHttpStatus) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (provider != null) {
            map.put("provider", provider);
        }
        if (upstreamHttpStatus > 0) {
            map.put("upstreamHttpStatus", upstreamHttpStatus);
        }
        return map;
    }

}
