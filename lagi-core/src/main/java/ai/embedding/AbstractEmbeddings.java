package ai.embedding;

import ai.common.exception.UpstreamProviderException;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class AbstractEmbeddings implements Embeddings {
    private static final int DEFAULT_BATCH_SIZE = 25;

    /** Logical provider name used in logs and exception metadata (e.g. "qwen", "openai", "ernie"). */
    protected abstract String providerName();

    /** Maximum number of texts per upstream API call. Subclasses may override. */
    protected int batchSize() {
        return DEFAULT_BATCH_SIZE;
    }

    /** Executes one batch against the underlying SDK or HTTP API. */
    protected abstract List<List<Float>> doCreateEmbeddingBatch(List<String> batchDocs);

    @Override
    public List<List<Float>> createEmbedding(List<String> docs) {
        if (docs == null || docs.isEmpty()) {
            return Collections.emptyList();
        }
        int step = Math.max(1, batchSize());
        List<List<Float>> result = new ArrayList<List<Float>>(docs.size());
        for (int i = 0; i < docs.size(); i += step) {
            List<String> batch = docs.subList(i, Math.min(i + step, docs.size()));
            List<List<Float>> batchResult = doCreateEmbeddingBatch(batch);
            if (batchResult != null) {
                result.addAll(batchResult);
            }
        }
        return result;
    }

    @Override
    public List<Float> createEmbedding(String doc) {
        List<List<Float>> result = createEmbedding(Collections.singletonList(doc));
        return result.isEmpty() ? null : result.get(0);
    }

    /**
     * Converts an upstream HTTP status code into a domain {@link UpstreamProviderException}.
     * Upstream 401/403 is always mapped to HTTP 502 (EMBEDDING_UPSTREAM_AUTH_FAILED).
     */
    protected UpstreamProviderException toUpstreamException(int httpStatus, Throwable cause) {
        if (httpStatus == 401 || httpStatus == 403) {
            return UpstreamProviderException.embeddingAuthFailed(providerName(), httpStatus, cause);
        }
        if (httpStatus == 429) {
            return UpstreamProviderException.rateLimited(providerName(), cause);
        }
        if (httpStatus == 408 || httpStatus == 504) {
            return UpstreamProviderException.timeout(providerName(), cause);
        }
        return UpstreamProviderException.badResponse(providerName(), httpStatus, cause);
    }

    protected UpstreamProviderException toIoUpstreamException(Throwable cause) {
        if (cause instanceof SocketTimeoutException) {
            return UpstreamProviderException.timeout(providerName(), cause);
        }
        return UpstreamProviderException.badResponse(providerName(), 0, cause);
    }
}
