package ai.agent.customer;

import ai.agent.customer.tools.FinishTool;
import ai.agent.customer.tools.StockQuoteTool;
import ai.config.pojo.AgentConfig;
import com.google.common.collect.Lists;

public class StockQuoteAgent extends CustomerAgent {
    public StockQuoteAgent(AgentConfig agentConfig) {
        super(agentConfig);
        StockQuoteTool stockQuoteTool = new StockQuoteTool();
        FinishTool finishTool = new FinishTool();
        this.toolInfoList = Lists.newArrayList(stockQuoteTool.getToolInfo(), finishTool.getToolInfo());
    }
}
