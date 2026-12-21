package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import com.google.common.collect.Lists;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.lang.reflect.Type;
import java.util.LinkedHashMap;
import java.util.Map;

public class BaiduSearchPicturesTool extends AbstractTool {

    public BaiduSearchPicturesTool() {
        init();
    }

    private void init() {
        name = "baidu_search_pictures";
        toolInfo = ToolInfo.builder().name("baidu_search_pictures")
                .description("这是一个百度搜图工具，可以根据您的关键词帮助您在网上搜索一些图片")
                .args(Lists.newArrayList(ToolArg.builder().name("msg").type("string").description("关键词").build())).build();
        register(this);
    }

    static String searchBingPictures(String msg) {
        String url = "https://cn.bing.com/images/search?q=" + OpenMeteoSupport.encode(msg);
        String html = ai.utils.ApiInvokeUtil.get(url, null,
                java.util.Collections.singletonMap("User-Agent", "Mozilla/5.0"), 20,
                java.util.concurrent.TimeUnit.SECONDS);
        if (html == null || html.trim().isEmpty()) {
            return "图片检索服务暂不可用";
        }
        Document document = Jsoup.parse(html);
        Element image = document.selectFirst(".iusc");
        if (image == null || image.attr("m").trim().isEmpty()) {
            return "没有找到相关图片";
        }
        try {
            Type type = new TypeToken<Map<String, Object>>() { }.getType();
            Map<String, Object> metadata = new Gson().fromJson(image.attr("m"), type);
            String imageUrl = metadata == null ? null : String.valueOf(metadata.get("murl"));
            if (imageUrl == null || imageUrl.trim().isEmpty() || "null".equals(imageUrl)) {
                return "没有找到相关图片";
            }
            Map<String, String> result = new LinkedHashMap<>();
            result.put("图片介绍", metadata.get("t") == null ? msg : String.valueOf(metadata.get("t")));
            result.put("图片地址", imageUrl);
            return new Gson().toJson(result);
        } catch (Exception ignored) {
            return "图片检索结果解析失败";
        }
    }

    private String search(String msg) {
        return searchBingPictures(msg);
    }


    @Override
    public String apply(Map<String, Object> args) {
        return search(args.get("msg").toString());
    }

    public static void main(String[] args) {
        BaiduSearchPicturesTool tool = new BaiduSearchPicturesTool();
        String result = tool.search("王腾有大帝之姿");
        System.out.println(result);
    }

}
