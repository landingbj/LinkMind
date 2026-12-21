package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import com.google.common.collect.Lists;

import java.util.Locale;
import java.util.Map;

public class ExchangeRateTool extends AbstractTool {
    public ExchangeRateTool() {
        name = "exchange_rate";
        toolInfo = ToolInfo.builder().name(name)
                .description("查询两种 ISO 货币代码之间的最新参考汇率，例如 USD、CNY、EUR、JPY")
                .args(Lists.newArrayList(
                        ToolArg.builder().name("from").type("string").description("源货币的三位代码，例如 USD").build(),
                        ToolArg.builder().name("to").type("string").description("目标货币的三位代码，例如 CNY").build(),
                        ToolArg.builder().name("amount").type("number").description("可选，待换算金额").build()))
                .build();
        register(this);
    }

    @Override
    public String apply(Map<String, Object> args) {
        String from = currency(args.get("from"));
        String to = currency(args.get("to"));
        if (from == null || to == null) {
            return "请提供三位 ISO 货币代码，例如 USD 和 CNY";
        }
        if (from.equals(to)) {
            return "1 " + from + " = 1 " + to;
        }
        Map<String, Object> root = OpenMeteoSupport.getJson(
                "http://www.floatrates.com/daily/" + from.toLowerCase(Locale.ROOT) + ".json");
        Object targetValue = root.get(to.toLowerCase(Locale.ROOT));
        if (!(targetValue instanceof Map)) {
            return "汇率服务暂不可用";
        }
        Map<?, ?> target = (Map<?, ?>) targetValue;
        Double rate = OpenMeteoSupport.number(target.get("rate"));
        if (rate == null) {
            return "暂不支持 " + to + " 的汇率查询";
        }
        StringBuilder result = new StringBuilder(String.format(Locale.ROOT,
                "参考汇率：1 %s = %.6f %s", from, rate, to));
        Double amount = OpenMeteoSupport.number(args.get("amount"));
        if (amount != null) {
            result.append(String.format(Locale.ROOT, "；%.2f %s 约等于 %.2f %s", amount, from, amount * rate, to));
        }
        Object updated = target.get("date");
        if (updated != null) {
            result.append("；数据更新时间：").append(updated);
        }
        return result.toString();
    }

    private String currency(Object value) {
        if (value == null) {
            return null;
        }
        String code = value.toString().trim().toUpperCase(Locale.ROOT);
        return code.matches("[A-Z]{3}") ? code : null;
    }
}
