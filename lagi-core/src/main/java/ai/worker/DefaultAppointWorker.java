package ai.worker;

import ai.agent.Agent;
import ai.agent.FunctionalAgentFallbacks;
import ai.config.pojo.WorkerConfig;
import ai.manager.AgentManager;
import ai.migrate.service.ImportedAgentStore;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatCompletionResult;
import ai.router.utils.RouteGlobal;
import ai.router.utils.RouterParser;
import ai.utils.qa.ChatCompletionUtil;
import cn.hutool.core.bean.BeanUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
public class DefaultAppointWorker extends RouteWorker {

    protected Map<String, Agent<ChatCompletionRequest, ChatCompletionResult>> agentMap = new ConcurrentHashMap<>();

    protected WorkerConfig workerConfig;

    public DefaultAppointWorker(WorkerConfig workerConfig) {
        this.workerConfig = workerConfig;
        ImportedAgentStore.ensureExternalAgentsRegistered();
        List<String> agents = RouterParser.getParams(workerConfig.getRoute());
        if(agents.size() == 1 && RouteGlobal.WILDCARD_STRING.equals(agents.get(0))) {
            List<Agent<?, ?>> allAgents = AgentManager.getInstance().agents();
            for (Agent<?, ?> agent : allAgents) {
                if(agent.getAgentConfig() !=null) {
                    try {
                        String appId = agent.getAgentConfig().getName();
                        agentMap.put(appId, FunctionalAgentFallbacks.resolve(
                                (Agent<ChatCompletionRequest, ChatCompletionResult>) agent));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        if(agents.size() > 1) {
            for (String agentId : agents) {
                Agent<ChatCompletionRequest, ChatCompletionResult> agent =
                        (Agent<ChatCompletionRequest, ChatCompletionResult>) AgentManager.getInstance().get(agentId);
                if(agent != null) {
                    agentMap.put(agent.getAgentConfig().getName(), FunctionalAgentFallbacks.resolve(agent));
                }
            }
        }
    }


    @Override
    public ChatCompletionResult work(ChatCompletionRequest data) {
        return call(data);
    }

    @Override
    public ChatCompletionResult call(ChatCompletionRequest data) {
        String agentId = (String)BeanUtil.getFieldValue(data, "agentId");
        Agent<ChatCompletionRequest, ChatCompletionResult> agent = resolveAgent(agentId);
        if (agent == null) {
            return null;
        }
        try {
            // An appointed request already identifies exactly one agent. Calling
            // it directly avoids treating the pass(%) route as infrastructure
            // required for every agent invocation.
            ChatCompletionResult result = agent.communicate(data);
            if (result == null) {
                return null;
            }
            try {
                SkillMap skillMap = new SkillMap();
                skillMap.saveAgentScore(agent.getAgentConfig(), ChatCompletionUtil.getLastMessage(data),
                        ChatCompletionUtil.getFirstAnswer(result));
            } catch (Exception ignored) {
            }
            return result;
        } catch (Exception e) {
            log.error("appointed agent {} work error", agentId, e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Agent<ChatCompletionRequest, ChatCompletionResult> resolveAgent(String agentId) {
        if (agentId == null || agentId.trim().isEmpty()) {
            return null;
        }
        Agent<ChatCompletionRequest, ChatCompletionResult> agent = agentMap.get(agentId);
        if (agent != null) {
            return agent;
        }
        ImportedAgentStore.ensureExternalAgentsRegistered();
        agent = (Agent<ChatCompletionRequest, ChatCompletionResult>) AgentManager.getInstance().get(agentId);
        if (agent != null && agent.getAgentConfig() != null) {
            agent = FunctionalAgentFallbacks.resolve(agent);
            agentMap.put(agentId, agent);
        }
        return agent;
    }

    @Override
    public void notify(ChatCompletionRequest data) {

    }
}
