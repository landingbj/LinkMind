package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import cn.hutool.core.util.StrUtil;
import com.google.common.collect.Lists;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import lombok.Setter;

import java.lang.reflect.Type;
import java.util.Map;


@Setter
public class WeatherSearchTool extends AbstractTool {

    private String token = "";

    public WeatherSearchTool() {
        init();
    }

    private void init() {
        name = "search_weather";
        toolInfo = ToolInfo.builder().name("search_weather")
                .description("这是一个天气查询工具可以帮助查询对应城市天气")
                .args(Lists.newArrayList(ToolArg.builder().name("city").type("string").description("所需查询的城市").build())).build();
        register(this);
    }

    public WeatherSearchTool(String token) {
        this.token = token;
        init();
    }

    private String search(String city) {
        OpenMeteoSupport.City location = OpenMeteoSupport.locate(city);
        if (location == null) {
            return "未找到" + city + "的地理位置";
        }
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + location.latitude
                + "&longitude=" + location.longitude
                + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m"
                + "&timezone=Asia%2FShanghai";
        Map<String, Object> map = OpenMeteoSupport.getJson(url);
        Object currentValue = map.get("current");
        if (!(currentValue instanceof Map)) {
            return "查询天气信息失败";
        }
        Map<String, Object> current = (Map<String, Object>) currentValue;
        Double weatherCode = OpenMeteoSupport.number(current.get("weather_code"));
        return StrUtil.format("{} 当前天气:{}，温度:{}°C，湿度:{}%，风速:{}km/h，观测时间:{}",
                location.name, weatherDescription(weatherCode), current.get("temperature_2m"),
                current.get("relative_humidity_2m"), current.get("wind_speed_10m"), current.get("time"));
    }

    private String weatherDescription(Double code) {
        if (code == null) return "未知";
        int value = code.intValue();
        if (value == 0) return "晴";
        if (value <= 2) return "少云";
        if (value == 3) return "阴";
        if (value <= 48) return "雾";
        if (value <= 57) return "毛毛雨";
        if (value <= 67) return "降雨";
        if (value <= 77) return "降雪";
        if (value <= 82) return "阵雨";
        if (value <= 86) return "阵雪";
        return "雷暴";
    }


    @Override
    public String apply(Map<String, Object> args) {
        return search((String) args.get("city"));
    }

    public static void main(String[] args) {
        String token = "xxxx";
        WeatherSearchTool weatherSearchTool = new WeatherSearchTool(token);
        String result = weatherSearchTool.search("北京");
        System.out.println(result);
    }

}
