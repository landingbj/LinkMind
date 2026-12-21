package ai.agent;

import ai.agent.customer.CityTravelRouteAgent;
import ai.agent.customer.ExchangeRateAgent;
import ai.agent.customer.StockQuoteAgent;
import ai.config.pojo.AgentConfig;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatCompletionResult;

public final class FunctionalAgentFallbacks {
    private FunctionalAgentFallbacks() {
    }

    public static Agent<ChatCompletionRequest, ChatCompletionResult> resolve(
            Agent<ChatCompletionRequest, ChatCompletionResult> configuredAgent) {
        if (configuredAgent == null || configuredAgent.getAgentConfig() == null) {
            return configuredAgent;
        }
        AgentConfig config = configuredAgent.getAgentConfig();
        String name = config.getName();
        if ("exchangeRate".equals(name)) {
            return new ExchangeRateAgent(config);
        }
        if ("stock".equals(name)) {
            return new StockQuoteAgent(config);
        }
        if ("mcp".equals(name)) {
            // The bundled MCP endpoints require credentials that are not configured in production.
            // Keep this entry functional with the same route-planning capability, without an MCP dependency.
            return new CityTravelRouteAgent(config);
        }
        return configuredAgent;
    }
}
