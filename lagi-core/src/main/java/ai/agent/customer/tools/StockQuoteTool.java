package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import ai.utils.ApiInvokeUtil;
import com.google.common.collect.Lists;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class StockQuoteTool extends AbstractTool {
    public StockQuoteTool() {
        name = "stock_quote";
        toolInfo = ToolInfo.builder().name(name)
                .description("查询沪深 A 股实时参考行情。参数可为六位股票代码，例如 600519 或 000001")
                .args(Lists.newArrayList(ToolArg.builder().name("code").type("string")
                        .description("股票代码，例如 600519").build()))
                .build();
        register(this);
    }

    @Override
    public String apply(Map<String, Object> args) {
        if (args.get("code") == null) {
            return "请提供六位股票代码";
        }
        String code = args.get("code").toString().replaceAll("(?i)^(sh|sz)", "").replaceAll("\\D", "");
        if (!code.matches("\\d{6}")) {
            return "股票代码格式应为六位数字，例如 600519";
        }
        String marketCode = (code.startsWith("6") || code.startsWith("5")) ? "sh" + code : "sz" + code;
        String response = ApiInvokeUtil.get("https://qt.gtimg.cn/q=" + marketCode, null,
                Collections.singletonMap("User-Agent", "Mozilla/5.0"), 15, TimeUnit.SECONDS);
        if (response == null || !response.contains("~")) {
            return "股票行情服务暂不可用";
        }
        int start = response.indexOf('"');
        int end = response.lastIndexOf('"');
        String[] fields = (start >= 0 && end > start ? response.substring(start + 1, end) : response).split("~", -1);
        if (fields.length < 34 || fields[1].trim().isEmpty()) {
            return "未找到股票代码 " + code + " 的行情";
        }
        return "股票：" + fields[1] + "（" + fields[2] + "）\n最新价：" + fields[3]
                + "\n昨收：" + fields[4] + "\n涨跌：" + fields[31] + "（" + fields[32]
                + "%）\n行情时间：" + fields[30] + "\n说明：数据来自公开行情接口，仅供参考，不构成投资建议。";
    }
}
