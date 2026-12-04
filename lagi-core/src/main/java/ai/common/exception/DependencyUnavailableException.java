package ai.common.exception;

import ai.common.exception.code.UpstreamErrorCode;
import ai.common.exception.code.VectorErrorCode;

import java.util.Collections;

public class DependencyUnavailableException extends LinkMindException {

    private static final long serialVersionUID = 1L;

    private final String component;

    public DependencyUnavailableException(ErrorCode errorCode, String component, String safeMessage, Throwable cause) {
        super(errorCode, safeMessage, cause,
                component == null ? null : Collections.<String, Object>singletonMap("component", component));
        this.component = component;
    }

    public static DependencyUnavailableException vectorStoreUnavailable(String storeName, Throwable cause) {
        return new DependencyUnavailableException(
                VectorErrorCode.VECTOR_STORE_UNAVAILABLE,
                storeName,
                VectorErrorCode.VECTOR_STORE_UNAVAILABLE.getDefaultMessage(),
                cause
        );
    }
    public static DependencyUnavailableException localDatabaseUnavailable(Throwable cause) {
        return new DependencyUnavailableException(
                VectorErrorCode.LOCAL_DATABASE_UNAVAILABLE,
                "sqlite",
                VectorErrorCode.LOCAL_DATABASE_UNAVAILABLE.getDefaultMessage(),
                cause
        );
    }

    public static DependencyUnavailableException noAvailableModel() {
        return new DependencyUnavailableException(
                UpstreamErrorCode.NO_AVAILABLE_MODEL,
                "llm-router",
                UpstreamErrorCode.NO_AVAILABLE_MODEL.getDefaultMessage(),
                null
        );
    }

    public String getComponent() {
        return component;
    }
}
