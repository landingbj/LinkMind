package ai.common.exception;

import ai.common.exception.code.AuthErrorCode;

public class AuthenticationException extends LinkMindException{

    private static final long serialVersionUID = 1L;

    public AuthenticationException(ErrorCode errorCode, String safeMessage) {
        super(errorCode, safeMessage, null, null);
    }

    public static AuthenticationException userKeyRequired() {
        return new AuthenticationException(AuthErrorCode.USER_KEY_REQUIRED,
                AuthErrorCode.USER_KEY_REQUIRED.getDefaultMessage());
    }

    public static AuthenticationException userKeyInvalid() {
        return new AuthenticationException(AuthErrorCode.USER_KEY_INVALID,
                AuthErrorCode.USER_KEY_INVALID.getDefaultMessage());
    }

    public static AuthenticationException userKeyRevoked() {
        return new AuthenticationException(AuthErrorCode.USER_KEY_REVOKED,
                AuthErrorCode.USER_KEY_REVOKED.getDefaultMessage());
    }

    public static AuthenticationException accessDenied(String safeMessage) {
        return new AuthenticationException(AuthErrorCode.ACCESS_DENIED, safeMessage);
    }
}
