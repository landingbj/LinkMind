package ai.agent;

import ai.agent.customer.tools.BaiduSearchPicturesTool;
import ai.agent.customer.tools.CityTravelRouteTool;
import ai.agent.customer.tools.ExchangeRateTool;
import ai.agent.customer.tools.HotNewsTool;
import ai.agent.customer.tools.SogouSearchPicturesTool;
import ai.agent.customer.tools.StockQuoteTool;
import ai.agent.customer.tools.WeatherSearchTool;
import ai.config.pojo.AgentConfig;
import ai.openai.pojo.ChatCompletionChoice;
import ai.openai.pojo.ChatCompletionRequest;
import ai.openai.pojo.ChatCompletionResult;
import ai.openai.pojo.ChatMessage;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs bounded public-information tools without asking an LLM to choose or
 * summarize the tool call. These agents must stay usable when chat backends
 * are unavailable or decline a tool invocation.
 */
public class FunctionalToolAgent extends Agent<ChatCompletionRequest, ChatCompletionResult> {
    private static final Pattern ROUTE_PATTERN = Pattern.compile("(?:从)?\\s*([^，,。；;？?\\s]+?)\\s*(?:到|至)\\s*([^，,。；;？?]+)");
    private static final Pattern STOCK_CODE_PATTERN = Pattern.compile("(?i)(?:sh|sz)?(\\d{6})");
    private static final Pattern AMOUNT_PATTERN = Pattern.compile("(?<![\\d.])(\\d+(?:\\.\\d+)?)\\s*(?:美元|美金|人民币|人民币元|元|韩元|日元|欧元|英镑|港币|澳元|加元|新加坡元|USD|CNY|KRW|JPY|EUR|GBP|HKD|AUD|CAD|SGD)", Pattern.CASE_INSENSITIVE);
    private static final Gson GSON = new Gson();
    private static final Type MAP_TYPE = new TypeToken<Map<String, Object>>() { }.getType();

    public FunctionalToolAgent(AgentConfig agentConfig) {
        this.agentConfig = agentConfig;
    }

    @Override
    public ChatCompletionResult communicate(ChatCompletionRequest request) {
        String answer;
        try {
            answer = execute(lastUserMessage(request));
        } catch (Exception e) {
            answer = "功能服务暂时不可用，请稍后再试。";
        }
        return response(answer);
    }

    private String execute(String question) {
        String name = agentConfig == null ? "" : agentConfig.getName();
        if ("baidu_search_pictures".equals(name) || "sogou_search_pictures".equals(name)) {
            return searchPictures(question, "sogou_search_pictures".equals(name));
        }
        if ("city_travel_route".equals(name) || "mcp".equals(name)) {
            return queryRoute(question);
        }
        if ("weather".equals(name)) {
            return queryWeather(question);
        }
        if ("exchangeRate".equals(name)) {
            return queryExchangeRate(question);
        }
        if ("stock".equals(name)) {
            return queryStock(question);
        }
        if ("hot_news".equals(name)) {
            return new HotNewsTool().apply(Collections.<String, Object>emptyMap());
        }
        return "该功能暂不支持直接调用。";
    }

    private String searchPictures(String question, boolean sogou) {
        String keyword = pictureKeyword(question);
        if (keyword.isEmpty()) {
            return "请输入要搜索的图片关键词，例如：搜索北京故宫图片。";
        }
        Map<String, Object> args = Collections.<String, Object>singletonMap("msg", keyword);
        String raw = sogou ? new SogouSearchPicturesTool().apply(args) : new BaiduSearchPicturesTool().apply(args);
        Map<String, Object> result = parseMap(raw);
        if (result.isEmpty()) {
            return raw;
        }
        String imageUrl = text(result.get("图片地址"));
        if (imageUrl.isEmpty()) {
            return raw;
        }
        String title = text(result.get("图片介绍"));
        return "已找到与“" + keyword + "”相关的图片" + (title.isEmpty() ? "。" : "：" + title)
                + "\n\n![" + (title.isEmpty() ? keyword : title) + "](" + imageUrl + ")";
    }

    private String queryRoute(String question) {
        String[] places = routePlaces(question);
        if (places == null) {
            return "请按“从北京到天津怎么走”说明出发地和目的地。";
        }
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("from", places[0]);
        args.put("to", places[1]);
        return new CityTravelRouteTool().apply(args);
    }

    private String queryWeather(String question) {
        String city = weatherCity(question);
        if (city.isEmpty()) {
            return "请说明要查询天气的城市，例如：北京今天天气怎么样？";
        }
        return new WeatherSearchTool().apply(Collections.<String, Object>singletonMap("city", city));
    }

    private String queryExchangeRate(String question) {
        List<String> currencies = currencies(question);
        if (currencies.size() < 2) {
            return "请说明两种货币，例如：100 美元可以兑换多少人民币？";
        }
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("from", currencies.get(0));
        args.put("to", currencies.get(1));
        Double amount = amount(question);
        if (amount != null) {
            args.put("amount", amount);
        }
        return new ExchangeRateTool().apply(args);
    }

    private String queryStock(String question) {
        Matcher matcher = STOCK_CODE_PATTERN.matcher(question == null ? "" : question);
        if (!matcher.find()) {
            return "请提供六位股票代码，例如：查询贵州茅台（600519）的最新行情。";
        }
        return new StockQuoteTool().apply(Collections.<String, Object>singletonMap("code", matcher.group(1)));
    }

    private String lastUserMessage(ChatCompletionRequest request) {
        if (request == null || request.getMessages() == null || request.getMessages().isEmpty()) {
            return "";
        }
        List<ChatMessage> messages = request.getMessages();
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage message = messages.get(i);
            if (message != null && message.getContent() != null && "user".equals(message.getRole())) {
                return message.getContent().trim();
            }
        }
        ChatMessage last = messages.get(messages.size() - 1);
        return last == null || last.getContent() == null ? "" : last.getContent().trim();
    }

    private String pictureKeyword(String question) {
        String keyword = question == null ? "" : question.trim();
        keyword = keyword.replaceFirst("^(?:请|帮我|麻烦)?(?:搜索|搜|查找|找一下|找)\\s*", "");
        keyword = keyword.replaceFirst("^(?:一|二|两|三|四|五|六|七|八|九|十|\\d+)张", "");
        keyword = keyword.replaceFirst("(?:的)?(?:高清)?(?:图片|照片|图像)$", "");
        return keyword.trim();
    }

    private String weatherCity(String question) {
        String input = question == null ? "" : question.trim();
        int weatherIndex = input.indexOf("天气");
        if (weatherIndex <= 0) {
            return "";
        }
        String city = input.substring(0, weatherIndex).trim();
        city = city.replaceFirst("^(?:查询|查一下|查|请查询|请问|帮我查询|帮我查|帮忙查|看一下)\\s*", "");
        city = city.replaceFirst("(?:今天|明天|后天|现在|当前|当地|的|气温|温度|情况|怎么样|如何|怎样|预报|查询)+$", "");
        return city.trim();
    }

    private String[] routePlaces(String question) {
        Matcher matcher = ROUTE_PATTERN.matcher(question == null ? "" : question);
        if (!matcher.find()) {
            return null;
        }
        String from = cleanPlace(matcher.group(1));
        String to = cleanPlace(matcher.group(2));
        if (from.isEmpty() || to.isEmpty()) {
            return null;
        }
        return new String[] {from, to};
    }

    private String cleanPlace(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = value.trim();
        cleaned = cleaned.replaceFirst("^(?:查询|请查询|帮我查询|从)", "");
        cleaned = cleaned.replaceFirst("(?:的)?(?:驾车|开车|自驾)?(?:路线|怎么走|怎么去|怎么到|如何走|如何去|交通).*?$", "");
        return cleaned.trim();
    }

    private List<String> currencies(String question) {
        String input = question == null ? "" : question.toUpperCase(Locale.ROOT);
        Map<String, String> names = new LinkedHashMap<>();
        names.put("新加坡元", "SGD");
        names.put("人民币元", "CNY");
        names.put("人民币", "CNY");
        names.put("美元", "USD");
        names.put("美金", "USD");
        names.put("韩元", "KRW");
        names.put("日元", "JPY");
        names.put("欧元", "EUR");
        names.put("英镑", "GBP");
        names.put("港币", "HKD");
        names.put("澳元", "AUD");
        names.put("加元", "CAD");

        List<CurrencyMatch> matches = new ArrayList<>();
        for (Map.Entry<String, String> entry : names.entrySet()) {
            int index = input.indexOf(entry.getKey());
            if (index >= 0) {
                matches.add(new CurrencyMatch(index, entry.getValue()));
            }
        }
        String[] codes = {"USD", "CNY", "KRW", "JPY", "EUR", "GBP", "HKD", "AUD", "CAD", "SGD"};
        for (String code : codes) {
            int index = input.indexOf(code);
            if (index >= 0) {
                matches.add(new CurrencyMatch(index, code));
            }
        }
        Collections.sort(matches);
        List<String> result = new ArrayList<>();
        for (CurrencyMatch match : matches) {
            if (!result.contains(match.code)) {
                result.add(match.code);
            }
        }
        if (result.size() < 2 && input.contains("元")) {
            result.add("CNY");
        }
        return result;
    }

    private Double amount(String question) {
        Matcher matcher = AMOUNT_PATTERN.matcher(question == null ? "" : question);
        if (!matcher.find()) {
            return null;
        }
        try {
            return Double.valueOf(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Map<String, Object> parseMap(String value) {
        try {
            Map<String, Object> result = GSON.fromJson(value, MAP_TYPE);
            return result == null ? Collections.<String, Object>emptyMap() : result;
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    private String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private ChatCompletionResult response(String answer) {
        ChatMessage message = ChatMessage.builder().role("assistant").content(answer).build();
        ChatCompletionChoice choice = new ChatCompletionChoice();
        choice.setIndex(0);
        choice.setMessage(message);
        choice.setFinish_reason("stop");
        ChatCompletionResult result = new ChatCompletionResult();
        result.setCreated(System.currentTimeMillis() / 1000L);
        result.setChoices(Collections.singletonList(choice));
        return result;
    }

    private static final class CurrencyMatch implements Comparable<CurrencyMatch> {
        private final int position;
        private final String code;

        private CurrencyMatch(int position, String code) {
            this.position = position;
            this.code = code;
        }

        @Override
        public int compareTo(CurrencyMatch other) {
            return Integer.compare(position, other.position);
        }
    }

    @Override public void connect() { }
    @Override public void terminate() { }
    @Override public void start() { }
    @Override public void stop() { }
    @Override public void send(ChatCompletionRequest request) { }
    @Override public ChatCompletionResult receive() { return null; }
}
