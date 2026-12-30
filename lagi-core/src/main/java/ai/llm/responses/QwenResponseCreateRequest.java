package ai.llm.responses;

import ai.openai.pojo.ThinkingParameters;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class QwenResponseCreateRequest extends ThinkingParameters {
    private String model;
    private String instructions;
    private Object input;
    private String previous_response_id;
    private Boolean stream;
    private Integer max_output_tokens;
    private List<ResponseTool> tools;
    private Object tool_choice;
    private Boolean parallel_tool_calls;
    private ResponseText text;
    private Double temperature;
    private Double top_p;
}
