package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import lombok.Setter;

import java.util.Arrays;
import java.util.Map;

@Setter
public class CityTravelRouteTool extends AbstractTool {

    public CityTravelRouteTool() {
        init();
    }

    private void init() {
        name = "city_travel_route";
        toolInfo = ToolInfo.builder().name("city_travel_route")
                .description("这是一个城市出行路线工具，可以帮助用户查询出行路线的详细信息，包括距离、油耗、过路费、耗时等")
                .args(Arrays.asList(
                        ToolArg.builder()
                                .name("from").type("string").description("出发城市")
                                .build(),
                        ToolArg.builder()
                                .name("to").type("string").description("目的城市")
                                .build()))
                .build();
        register(this);
    }

    public String getCityTravelRoute(String from, String to) {
        OpenMeteoSupport.City origin = OpenMeteoSupport.locate(from);
        OpenMeteoSupport.City destination = OpenMeteoSupport.locate(to);
        if (origin == null || destination == null) {
            return "未找到出发地或目的地，请使用城市或地点全称";
        }
        String url = "https://router.project-osrm.org/route/v1/driving/"
                + origin.longitude + "," + origin.latitude + ";"
                + destination.longitude + "," + destination.latitude + "?overview=false";
        Map<String, Object> response = OpenMeteoSupport.getJson(url);
        Object routesValue = response.get("routes");
        if (!(routesValue instanceof java.util.List) || ((java.util.List<?>) routesValue).isEmpty()) {
            return "没有找到可用驾车路线";
        }
        Object first = ((java.util.List<?>) routesValue).get(0);
        if (!(first instanceof Map)) {
            return "没有找到可用驾车路线";
        }
        Map<String, Object> route = (Map<String, Object>) first;
        Double distance = OpenMeteoSupport.number(route.get("distance"));
        Double duration = OpenMeteoSupport.number(route.get("duration"));
        if (distance == null || duration == null) {
            return "路线服务返回的数据不完整";
        }
        return String.format("驾车路线：%s 至 %s\n预计距离：%.1f 公里\n预计行程：%d 小时 %d 分钟\n说明：路线基于公开道路数据估算，实时拥堵和收费请以导航应用为准。",
                origin.name, destination.name, distance / 1000D, (int) (duration / 3600D),
                (int) ((duration % 3600D) / 60D));
    }

    @Override
    public String apply(Map<String, Object> args) {
        String from = (String) args.get("from");
        String to = (String) args.get("to");
        return getCityTravelRoute(from, to);
    }

    public static void main(String[] args) {
        CityTravelRouteTool cityTravelRouteTool = new CityTravelRouteTool();
        String result = cityTravelRouteTool.getCityTravelRoute("武汉", "北京");
        System.out.println(result);
    }
}
