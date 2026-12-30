package ai.openai.pojo;

import ai.llm.pojo.EnhanceChatCompletionRequest;
import ai.utils.qa.ChatCompletionUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatCompletionRequestTest {

    @Test
    void parallelRequestCloneKeepsNativeThinkingControls() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String fields = "{\"thinking\":{\"type\":\"disabled\"},\"enable_thinking\":false,"
                + "\"reasoning\":{\"effort\":\"high\"},\"reasoning_effort\":\"low\",\"thinking_budget\":0}";
        ChatCompletionRequest source = mapper.readValue(fields, ChatCompletionRequest.class);
        ChatCompletionRequest copy = ChatCompletionUtil.cloneChatCompletionRequest(source);
        assertEquals(mapper.readTree(fields), mapper.valueToTree(copy.thinkingParameters()));
    }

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
