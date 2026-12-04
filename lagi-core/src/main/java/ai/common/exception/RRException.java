package ai.common.exception;

import ai.common.exception.code.CommonErrorCode;
import ai.common.exception.code.UpstreamErrorCode;

import ai.llm.utils.LLMErrorConstants;

/**
 * @program: RRException
 * @description: restful response exception
 * @author: linzhen
 * @create: 2023-06-29 09:00
 **/
public class RRException extends LinkMindException {
    private static final long serialVersionUID = 1L;
    private int code = 500;
    private String msg;

    public RRException() {
        super(CommonErrorCode.INTERNAL_ERROR, CommonErrorCode.INTERNAL_ERROR.getDefaultMessage(), null, null);
    }

    public RRException(String msg) {
        super(CommonErrorCode.INTERNAL_ERROR, sanitizeLegacyMsg(msg, CommonErrorCode.INTERNAL_ERROR), null, null);
        this.msg = msg;
    }
    public RRException(int code, String msg) {
        this(code, msg, null);
    }

    public RRException(int code, String msg, Throwable cause) {
        super(mapLegacyCode(code), sanitizeLegacyMsg(msg, mapLegacyCode(code)), cause, null);
        this.code = code;
        this.msg = msg;
    }

    public RRException(ErrorCode errorCode, String safeMessage, Throwable cause) {
        super(errorCode, safeMessage, cause, null);
        this.code = errorCode.getHttpStatus();
        this.msg = getSafeMessage();
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getMsg() {
        return msg != null ? msg : getSafeMessage();
    }

    public void setMsg(String msg) {
        this.msg = msg;
    }

    private static ErrorCode mapLegacyCode(int legacyCode) {
        if (LLMErrorConstants.INVALID_REQUEST_ERROR.equals(legacyCode) || legacyCode == 400) {
            return CommonErrorCode.INVALID_REQUEST;
        }
        if (LLMErrorConstants.CONTENT_SAFETY_BLOCKED.equals(legacyCode)) {
            return CommonErrorCode.CONTENT_SAFETY_BLOCKED;
        }
        if (LLMErrorConstants.INVALID_AUTHENTICATION_ERROR.equals(legacyCode)
                || LLMErrorConstants.PERMISSION_DENIED_ERROR.equals(legacyCode)) {
            return UpstreamErrorCode.LLM_UPSTREAM_AUTH_FAILED;
        }
        if (LLMErrorConstants.RESOURCE_NOT_FOUND_ERROR.equals(legacyCode) || legacyCode == 404) {
            return CommonErrorCode.RESOURCE_NOT_FOUND;
        }
        if (LLMErrorConstants.RATE_LIMIT_REACHED_ERROR.equals(legacyCode) || legacyCode == 429) {
            return UpstreamErrorCode.UPSTREAM_RATE_LIMITED;
        }
        if (LLMErrorConstants.TIME_OUT.equals(legacyCode) || legacyCode == 504) {
            return UpstreamErrorCode.UPSTREAM_TIMEOUT;
        }
        if (LLMErrorConstants.NO_AVAILABLE_MODEL.equals(legacyCode) || legacyCode == 503) {
            return UpstreamErrorCode.NO_AVAILABLE_MODEL;
        }
        if (LLMErrorConstants.SERVER_ERROR.equals(legacyCode)
                || LLMErrorConstants.OTHER_ERROR.equals(legacyCode)
                || legacyCode == 502) {
            return UpstreamErrorCode.UPSTREAM_BAD_RESPONSE;
        }
        return CommonErrorCode.INTERNAL_ERROR;
    }

    /**
     * Prevents raw upstream JSON blobs or Java exception text stored in legacy RRException.msg
     * from leaking verbatim when rendered through the safe ApiError pipeline.
     */
    private static String sanitizeLegacyMsg(String rawMsg, ErrorCode mapped) {
        if (rawMsg == null || rawMsg.trim().isEmpty()) {
            return mapped.getDefaultMessage();
        }
        String trimmed = rawMsg.trim();
        if (trimmed.contains("Exception:") || trimmed.contains("at ai.") || trimmed.contains("status body:")) {
            return mapped.getDefaultMessage();
        }
        return trimmed;
    }
}

