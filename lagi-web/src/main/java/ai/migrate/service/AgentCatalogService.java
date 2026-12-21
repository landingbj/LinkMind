package ai.migrate.service;

import ai.agent.Agent;
import ai.manager.AgentManager;
import ai.migrate.pojo.AgentListItem;
import ai.migrate.pojo.AgentListResponse;
import ai.migrate.pojo.ImportedAgentProfile;
import ai.migrate.service.ImportedAgentStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AgentCatalogService {
    private static final Set<String> HIDDEN_AGENT_IDS = new java.util.HashSet<>(
            java.util.Arrays.asList(
                    "zhiPu", "news", "travel", "sogou",
                    "citic", "yiYan", "yuanQi", "xiaohongshu", "youdao",
                    // No compliant live data source or configured business datasource is available.
                    "dishonest", "ticket", "text_to_sql_search",
                    // The migrated history assistant has no bounded response time in production.
                    "imported_agent"));

    public AgentListResponse listAgents() {
        ImportedAgentStore.ensureExternalAgentsRegistered();
        Map<String, ImportedAgentProfile> importedProfiles = ImportedAgentStore.loadImportedProfilesByAgentId();
        List<AgentListItem> items = new ArrayList<>();
        for (Agent<?, ?> agent : AgentManager.getInstance().agents()) {
            if (agent == null || agent.getAgentConfig() == null || agent.getAgentConfig().getName() == null) {
                continue;
            }
            String agentId = agent.getAgentConfig().getName();
            if (HIDDEN_AGENT_IDS.contains(agentId)) {
                continue;
            }
            ImportedAgentProfile profile = importedProfiles.get(agentId);
            AgentListItem item = new AgentListItem();
            item.setAgentId(agentId);
            item.setTitle(profile != null && !isBlank(profile.getDisplayName()) ? profile.getDisplayName() : agentId);
            item.setDescription(profile == null ? agentDescription(agentId) : safe(profile.getDescription()));
            item.setImported(profile != null);
            item.setSource(profile == null ? "yaml" : "import");
            if (profile != null) {
                item.setTemplateIssues("请描述你想继续讨论的内容，我会结合已导入的对话继续协助。");
            } else {
                item.setTemplateIssues(starterPrompt(agentId));
            }
            items.add(item);
        }
        items.sort(Comparator.comparing(AgentListItem::getImported).reversed()
                .thenComparing(AgentListItem::getTitle, String.CASE_INSENSITIVE_ORDER));
        AgentListResponse response = new AgentListResponse();
        response.setAgents(items);
        return response;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String starterPrompt(String agentId) {
        if (agentId == null) {
            return "请输入你的需求，我会为你提供帮助。";
        }
        switch (agentId) {
            case "baidu_search_pictures":
                return "帮我搜索一张北京故宫的高清图片";
            case "sogou_search_pictures":
                return "帮我搜索一张适合做手机壁纸的日落海边图片";
            case "city_travel_route":
                return "查询北京到天津的驾车路线";
            case "mcp":
                return "从北京西站到故宫博物院怎么走";
            case "weather":
                return "查询上海今天的天气";
            case "exchangeRate":
                return "100 美元可以兑换多少人民币？";
            case "stock":
                return "查询贵州茅台（600519）的最新行情";
            case "hot_news":
                return "查看今天的热点新闻";
            default:
                return "请输入你的需求，我会为你提供帮助。";
        }
    }

    private String agentDescription(String agentId) {
        if (agentId == null) {
            return "";
        }
        switch (agentId) {
            case "baidu_search_pictures":
            case "sogou_search_pictures":
                return "根据关键词搜索网络图片";
            case "city_travel_route":
                return "查询城市间的驾车路线、距离和预计行程";
            case "mcp":
                return "查询地点之间的出行路线";
            case "weather":
                return "查询指定城市的当前天气";
            case "exchangeRate":
                return "查询货币之间的参考汇率并换算金额";
            case "stock":
                return "查询沪深 A 股的参考行情";
            case "hot_news":
                return "查看当前热点新闻";
            default:
                return "";
        }
    }
}
