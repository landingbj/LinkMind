package ai.config.pojo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
public class FilterConfig {
    private Long id;
    private String name;
    private List<FilterRule> groups;
    private String rules;
    @JsonProperty("filter_window_length")
    private int filterWindowLength;

    /**
     * Origin shown by the security configuration page. It is runtime metadata
     * only and is never persisted as part of a database rule.
     */
    private String source;
    private Boolean readOnly;
    private Boolean overridden;
    private Integer overriddenRuleCount;
    private Integer ruleCount;
}
