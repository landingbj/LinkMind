package ai.config.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class FilterRule {
    private String level;
    private String mask="***";
    private String rules;
    /** Optional built-in rule label from the bundled JSON catalogue. */
    private String type;
    /** Keeps a bundled regular expression intact instead of tokenizing it. */
    private Boolean literal;
}
