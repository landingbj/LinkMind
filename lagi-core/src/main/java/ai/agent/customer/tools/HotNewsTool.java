package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolInfo;
import cn.hutool.core.util.StrUtil;
import com.google.common.collect.Lists;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import lombok.Setter;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

@Setter
public class HotNewsTool extends AbstractTool {

    public HotNewsTool() {
        init();
    }

    private void init() {
        name = "hot_news";
        toolInfo = ToolInfo.builder().name("hot_news")
                .description("这是一个获取今日热点新闻的工具，可以帮助用户查询当前热门新闻")
                .args(Lists.newArrayList())
                .build();
        register(this);
    }

    public String getHotNews() {
        String response = ai.utils.ApiInvokeUtil.get("https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc", null,
                java.util.Collections.singletonMap("User-Agent", "Mozilla/5.0"), 20,
                java.util.concurrent.TimeUnit.SECONDS);
        if (response == null || response.trim().isEmpty()) {
            return "热点新闻服务暂不可用";
        }
        Type type = new TypeToken<Map<String, Object>>() { }.getType();
        Map<String, Object> root = new Gson().fromJson(response, type);
        Object dataValue = root == null ? null : root.get("data");
        if (!(dataValue instanceof List)) {
            return "热点新闻服务返回的数据不完整";
        }
        StringBuilder news = new StringBuilder();
        int count = 0;
        for (Object value : (List<?>) dataValue) {
            if (!(value instanceof Map)) {
                continue;
            }
            Map<?, ?> item = (Map<?, ?>) value;
            Object titleValue = item.get("Title");
            String title = titleValue == null ? "" : titleValue.toString().trim();
            if (title.trim().isEmpty()) {
                continue;
            }
            Object hotValue = item.get("HotValue");
            String hot = hotValue == null ? "" : hotValue.toString();
            news.append(StrUtil.format("{}. {}{}\n", ++count, title,
                    hot.isEmpty() ? "" : "（热度 " + hot + "）"));
            if (count >= 8) {
                break;
            }
        }
        return count > 0 ? news.toString() : "暂无热点新闻";
    }

    @Override
    public String apply(Map<String, Object> args) {
        return getHotNews();
    }

    public static void main(String[] args) {
        HotNewsTool hotNewsTool = new HotNewsTool();
        String result = hotNewsTool.getHotNews();
        System.out.println(result);
    }
}
