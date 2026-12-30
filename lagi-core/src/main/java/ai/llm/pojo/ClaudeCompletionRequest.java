package ai.llm.pojo;

import ai.openai.pojo.ThinkingParameters;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@Builder
@EqualsAndHashCode(callSuper = true)
public class ClaudeCompletionRequest extends ThinkingParameters {
    private String model;
    private Integer max_tokens;
    private Double temperature;
    private Boolean stream;
    private List<Message> messages;
    private String system;

    @Data
    @Builder
    public static class Message {
        private String role;
        private String content;
    }
}
