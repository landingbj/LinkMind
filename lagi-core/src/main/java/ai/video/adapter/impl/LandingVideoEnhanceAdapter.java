package ai.video.adapter.impl;

import ai.annotation.VideoEnhance;
import ai.common.ModelService;
import ai.common.client.AiServiceCall;
import ai.common.client.AiServiceInfo;
import ai.common.pojo.MmeditingInferenceRequest;
import ai.common.pojo.Response;
import ai.manager.OSSManager;
import ai.oss.UniversalOSS;
import ai.video.adapter.Video2EnhanceAdapter;
import ai.video.pojo.VideoEnhanceRequest;
import ai.video.pojo.VideoJobResponse;
import cn.hutool.core.util.StrUtil;
import com.google.gson.Gson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.UUID;

/**
 * Legacy Landing video-enhancement service backed by VideoService.mmeditingInference.
 */
@VideoEnhance(company = "landing", modelNames = "landing-mmediting")
public class LandingVideoEnhanceAdapter extends ModelService implements Video2EnhanceAdapter {

    private static final Logger log = LoggerFactory.getLogger(LandingVideoEnhanceAdapter.class);

    private final Gson gson = new Gson();
    private final AiServiceCall call = new AiServiceCall();

    // Injected by MultimodalAIManager from the model entry's oss setting.
    private UniversalOSS universalOSS;

    @Override
    public boolean verify() {
        return getOss() != null;
    }

    @Override
    public VideoJobResponse enhance(VideoEnhanceRequest request) {
        try {
            if (request == null) {
                throw new IllegalArgumentException("Video enhancement request is required");
            }
            MmeditingInferenceRequest serviceRequest = new MmeditingInferenceRequest();
            serviceRequest.setVideoUrl(resolveVideoUrl(request.getVideoURL()));

            String[] result = call.callWS(AiServiceInfo.WSVdoUrl, "mmeditingInference",
                    new Object[] {gson.toJson(serviceRequest)});
            if (result == null || result.length == 0 || StrUtil.isBlank(result[0])) {
                log.warn("Landing video enhancement returned no result");
                return null;
            }

            Response response = gson.fromJson(result[0], Response.class);
            if (response == null || StrUtil.isBlank(response.getData())) {
                log.warn("Landing video enhancement failed: {}", response == null ? "empty response" : response.getMsg());
                return null;
            }
            return VideoJobResponse.builder()
                    .status(response.getStatus())
                    .data(response.getData())
                    .message(response.getMsg())
                    .build();
        } catch (Exception e) {
            log.warn("Landing video enhancement request failed: {}", e.getMessage());
            return null;
        }
    }

    private String resolveVideoUrl(String videoUrl) {
        if (isHttpUrl(videoUrl)) {
            return videoUrl;
        }
        if (StrUtil.isBlank(videoUrl)) {
            throw new IllegalArgumentException("Video path is required");
        }
        File file = new File(videoUrl);
        if (!file.isFile()) {
            throw new IllegalArgumentException("Video file does not exist");
        }
        UniversalOSS oss = getOss();
        if (oss == null) {
            throw new IllegalStateException("Landing OSS is not configured");
        }
        String uploaded = oss.upload("mmediting/" + UUID.randomUUID() + "-" + file.getName(), file);
        if (StrUtil.isBlank(uploaded)) {
            throw new IllegalStateException("Unable to upload video for enhancement");
        }
        return uploaded;
    }

    private UniversalOSS getOss() {
        return universalOSS != null ? universalOSS : OSSManager.getInstance().getOss("landing");
    }

    private static boolean isHttpUrl(String value) {
        if (StrUtil.isBlank(value)) {
            return false;
        }
        try {
            String protocol = new URL(value).getProtocol();
            return "http".equalsIgnoreCase(protocol) || "https".equalsIgnoreCase(protocol);
        } catch (Exception ignored) {
            return false;
        }
    }
}
