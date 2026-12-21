package ai.agent.customer;

import ai.agent.customer.tools.ExchangeRateTool;
import ai.agent.customer.tools.FinishTool;
import ai.config.pojo.AgentConfig;
import com.google.common.collect.Lists;

public class ExchangeRateAgent extends CustomerAgent {
    public ExchangeRateAgent(AgentConfig agentConfig) {
        super(agentConfig);
        ExchangeRateTool exchangeRateTool = new ExchangeRateTool();
        FinishTool finishTool = new FinishTool();
        this.toolInfoList = Lists.newArrayList(exchangeRateTool.getToolInfo(), finishTool.getToolInfo());
    }
}
