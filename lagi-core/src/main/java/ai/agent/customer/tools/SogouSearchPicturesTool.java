package ai.agent.customer.tools;

import ai.agent.customer.pojo.ToolArg;
import ai.agent.customer.pojo.ToolInfo;
import com.google.common.collect.Lists;
import java.util.Map;

public class SogouSearchPicturesTool extends AbstractTool {

    public SogouSearchPicturesTool() {
        init();
    }

    private void init() {
        name = "sogou_search_pictures";
        toolInfo = ToolInfo.builder().name("sogou_search_pictures")
                .description("这是一个搜狗搜图工具，可以根据您的关键词帮助您在网上搜索一张图片")
                .args(Lists.newArrayList(ToolArg.builder().name("msg").type("string").description("关键词").build())).build();
        register(this);
    }

    private String search(String msg) {
        return BaiduSearchPicturesTool.searchBingPictures(msg);
    }


    @Override
    public String apply(Map<String, Object> args) {
        return search(args.get("msg").toString());
    }

    public static void main(String[] args) {
        SogouSearchPicturesTool tool = new SogouSearchPicturesTool();
        String result = tool.search("王腾有大帝之姿");
        System.out.println(result);
    }

}
