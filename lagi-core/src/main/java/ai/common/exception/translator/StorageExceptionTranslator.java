package ai.common.exception.translator;

import ai.common.exception.ApiError;
import ai.common.exception.code.UpstreamErrorCode;
import ai.common.exception.code.VectorErrorCode;
import tech.amikos.chromadb.handler.ApiException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.util.concurrent.TimeoutException;

/**
 * Translates database, vector store (Chroma/SQLite), and network timeout failures
 * into HTTP 503 / 504 without leaking SQL statements, file paths, or internal hosts.
 */
public class StorageExceptionTranslator implements ExceptionTranslator {

    @Override
    public int order() {
        return 50;
    }

    @Override
    public boolean supports(Throwable ex) {
        return ex instanceof SQLException
                || ex instanceof ApiException
                || ex instanceof SocketTimeoutException
                || ex instanceof TimeoutException
                || ex instanceof ConnectException;
    }

    @Override
    public ApiError translate(Throwable ex, String requestId) {
        if (ex instanceof SocketTimeoutException || ex instanceof TimeoutException) {
            return ApiError.from(UpstreamErrorCode.UPSTREAM_TIMEOUT, null, requestId);
        }
        if (ex instanceof SQLException) {
            return ApiError.from(VectorErrorCode.LOCAL_DATABASE_UNAVAILABLE, null, requestId);
        }
        return ApiError.from(VectorErrorCode.VECTOR_STORE_UNAVAILABLE, null, requestId);
    }
}
