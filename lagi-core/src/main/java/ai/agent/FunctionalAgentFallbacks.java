package ai.agent;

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
        Agent<ChatCompletionRequest, ChatCompletionResult> fallback = resolve(configuredAgent.getAgentConfig());
        return fallback == null ? configuredAgent : fallback;
    }

    public static Agent<ChatCompletionRequest, ChatCompletionResult> resolve(AgentConfig config) {
        if (config != null && isDeterministicToolAgent(config.getName())) {
            return new FunctionalToolAgent(config);
        }
        return null;
    }

    public static boolean isDeterministicToolAgent(String agentId) {
        return "baidu_search_pictures".equals(agentId)
                || "sogou_search_pictures".equals(agentId)
                || "city_travel_route".equals(agentId)
                || "mcp".equals(agentId)
                || "weather".equals(agentId)
                || "exchangeRate".equals(agentId)
                || "stock".equals(agentId)
                || "hot_news".equals(agentId);
    }
}
