package ai.llm.service;

import ai.openai.pojo.Usage;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

public class TokenUsageQueue {
    private static final TokenUsageQueue INSTANCE = new TokenUsageQueue();
    private final BlockingQueue<TokenUsageRecord> queue = new LinkedBlockingQueue<TokenUsageRecord>();

    private TokenUsageQueue() {
    }

    public static TokenUsageQueue getInstance() {
        return INSTANCE;
    }

    public boolean enqueue(String apiKey, int modelId, String modelName, String billingMode, Usage usage,
                           long occurredAtEpochSeconds) {
        if (usage == null) {
            return false;
        }
        if (modelId <= 0) {
            return false;
        }
        if (modelName == null || modelName.trim().isEmpty()) {
            return false;
        }
        // offer is non-blocking; it returns immediately.
        return queue.offer(new TokenUsageRecord(apiKey, modelId, modelName.trim(), billingMode, usage,
                occurredAtEpochSeconds));
    }

    public TokenUsageRecord poll() {
        return queue.poll();
    }

    public TokenUsageRecord take() throws InterruptedException {
        return queue.take();
    }

    public static class TokenUsageRecord {
        private final String apiKey;
        private final int modelId;
        private final String modelName;
        private final String billingMode;
        private final Usage usage;
        private final long occurredAtEpochSeconds;

        public TokenUsageRecord(String apiKey, int modelId, String modelName, String billingMode, Usage usage,
                                long occurredAtEpochSeconds) {
            this.apiKey = apiKey;
            this.modelId = modelId;
            this.modelName = modelName;
            this.billingMode = billingMode;
            this.usage = usage;
            this.occurredAtEpochSeconds = occurredAtEpochSeconds;
        }

        public String getApiKey() {
            return apiKey;
        }

        public String getModelName() {
            return modelName;
        }

        public int getModelId() {
            return modelId;
        }

        public String getBillingMode() {
            return billingMode;
        }

        public Usage getUsage() {
            return usage;
        }

        public long getOccurredAtEpochSeconds() {
            return occurredAtEpochSeconds;
        }
    }
}
