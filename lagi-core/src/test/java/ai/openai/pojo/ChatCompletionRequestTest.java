package ai.openai.pojo;

import ai.llm.pojo.EnhanceChatCompletionRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatCompletionRequestTest {

    @Test
    public void preservesCallerKeysWhenCopiedToEnhancedRequest() {
        ChatCompletionRequest source = new ChatCompletionRequest();
        source.setApiKey("sk-request-key");
        source.setUserApiKey("sk-caller-key");

        EnhanceChatCompletionRequest target = new EnhanceChatCompletionRequest();
        source.copyAccountAttributionTo(target);

        assertEquals("sk-request-key", target.getApiKey());
        assertEquals("sk-caller-key", target.getUserApiKey());
    }
}
