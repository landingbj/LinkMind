package ai.llm.service;

import ai.openai.pojo.Usage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TokenUsageServiceTest {

    @Test
    void forwardsUpstreamOccurrenceTimeToSaas() throws Exception {
        Usage usage = new Usage();
        usage.setPrompt_tokens(12L);
        usage.setCompletion_tokens(34L);
        TokenUsageQueue.TokenUsageRecord record = new TokenUsageQueue.TokenUsageRecord(
                "sk-test", 263, "deepseek-v4-pro", "standard", usage, 1797909136L);

        Method method = TokenUsageService.class.getDeclaredMethod("buildCalculateUsagePayload",
                TokenUsageQueue.TokenUsageRecord.class);
        method.setAccessible(true);
        String payload = (String) method.invoke(TokenUsageService.getInstance(), record);

        JsonObject json = JsonParser.parseString(payload).getAsJsonObject();
        assertEquals(1797909136L, json.get("occurredAt").getAsLong());
        assertEquals(263, json.get("modelId").getAsInt());
        assertEquals(12L, json.get("inputTokens").getAsLong());
        assertEquals(34L, json.get("outputTokens").getAsLong());
    }
}
