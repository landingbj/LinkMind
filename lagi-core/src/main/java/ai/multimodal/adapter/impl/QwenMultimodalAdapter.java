package ai.multimodal.adapter.impl;

import ai.audio.adapter.IAudioAdapter;
import ai.annotation.ASR;
import ai.annotation.ImgEnhance;
import ai.annotation.Img2Text;
import ai.annotation.ImgGen;
import ai.annotation.TTS;
import ai.common.ModelService;
import ai.common.exception.RRException;
import ai.common.pojo.AsrResult;
import ai.common.pojo.AudioRequestParam;
import ai.common.pojo.FileRequest;
import ai.common.pojo.ImageGenerationData;
import ai.common.pojo.ImageGenerationRequest;
import ai.common.pojo.ImageGenerationResult;
import ai.common.pojo.ImageToTextResponse;
import ai.common.pojo.TTSRequestParam;
import ai.common.pojo.TTSResult;
import ai.image.adapter.IImage2TextAdapter;
import ai.image.adapter.IImageGenerationAdapter;
import ai.image.adapter.ImageEnhanceAdapter;
import ai.image.pojo.ImageEnhanceRequest;
import ai.oss.UniversalOSS;
import ai.utils.LagiGlobal;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * DashScope native multimodal APIs. These APIs are not OpenAI-compatible:
 * audio and image generation use the multimodal-generation endpoint, while
 * batch ASR is an asynchronous task API.
 */
@ASR(company = "alibaba", modelNames = "qwen3-asr-flash")
@TTS(company = "alibaba", modelNames = "qwen3-tts-flash")
@Img2Text(company = "alibaba", modelNames = "qwen3-vl-plus")
@ImgGen(company = "alibaba", modelNames = "qwen-image-2.0")
@ImgEnhance(company = "alibaba", modelNames = "qwen-image-2.1-turbo")
public class QwenMultimodalAdapter extends ModelService
        implements IAudioAdapter, IImage2TextAdapter, IImageGenerationAdapter, ImageEnhanceAdapter {

    private static final Logger log = LoggerFactory.getLogger(QwenMultimodalAdapter.class);
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final String VISION_ENDPOINT = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions";
    private static final String MULTIMODAL_ENDPOINT = "https://dashscope.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation";
    private static final String ASR_ENDPOINT = "https://dashscope.aliyuncs.com/api/v1/services/audio/asr/transcription";
    private static final String TASK_ENDPOINT = "https://dashscope.aliyuncs.com/api/v1/tasks/";
    private static final int ASR_MAX_POLL_ATTEMPTS = 90;

    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build();

    // Injected by MultimodalAIManager when the model config declares oss.
    private UniversalOSS universalOSS;

    @Override
    public ImageToTextResponse toText(FileRequest param) {
        if (param == null || StrUtil.isBlank(param.getImageUrl())) {
            return ImageToTextResponse.error();
        }
        try {
            JSONObject response = postJson(visionEndpoint(), buildVisionPayload(
                    getModel(), visionPrompt(param), toImageReference(param.getImageUrl())), false);
            String caption = extractVisionText(response);
            return StrUtil.isBlank(caption) ? ImageToTextResponse.error() : ImageToTextResponse.success(caption);
        } catch (Exception e) {
            log.warn("Qwen vision request failed: {}", e.getMessage());
            return ImageToTextResponse.error();
        }
    }

    static JSONObject buildVisionPayload(String model, String prompt, String imageReference) {
        JSONArray content = new JSONArray();
        content.add(new JSONObject().set("type", "text").set("text", prompt));
        content.add(new JSONObject().set("type", "image_url")
                .set("image_url", new JSONObject().set("url", imageReference)));
        JSONArray messages = new JSONArray();
        messages.add(new JSONObject().set("role", "user").set("content", content));
        return new JSONObject().set("model", model).set("messages", messages);
    }

    @Override
    public ImageGenerationResult generations(ImageGenerationRequest request) {
        if (request == null || StrUtil.isBlank(request.getPrompt())) {
            throw new RRException("Qwen image generation requires a prompt");
        }
        JSONObject payload = new JSONObject();
        payload.set("model", getModel());
        JSONArray content = new JSONArray();
        content.add(new JSONObject().set("text", request.getPrompt()));
        JSONArray messages = new JSONArray();
        messages.add(new JSONObject().set("role", "user").set("content", content));
        payload.set("input", new JSONObject().set("messages", messages));
        JSONObject parameters = new JSONObject();
        parameters.set("size", normalizeImageSize(request.getSize()));
        payload.set("parameters", parameters);

        JSONObject response = postJson(MULTIMODAL_ENDPOINT, payload, false);
        List<ImageGenerationData> images = new ArrayList<>();
        for (String url : collectUrls(response, "url", "image", "image_url")) {
            images.add(ImageGenerationData.builder().url(url).build());
        }
        for (String base64 : collectStrings(response, "b64_json", "base64", "base64_image")) {
            images.add(ImageGenerationData.builder().base64Image(base64).build());
        }
        if (images.isEmpty()) {
            throw new RRException("Qwen image generation did not return an image");
        }
        return ImageGenerationResult.builder()
                .created(System.currentTimeMillis() / 1000)
                .dataType(images.get(0).getUrl() == null ? "base64" : "url")
                .data(images)
                .build();
    }

    @Override
    public ai.common.pojo.ImageEnhanceResult enhance(ImageEnhanceRequest request) {
        if (request == null || StrUtil.isBlank(request.getImageUrl())) {
            return ai.common.pojo.ImageEnhanceResult.builder().type("base64").data(null).build();
        }
        try {
            JSONArray content = new JSONArray();
            content.add(new JSONObject().set("image", toImageReference(request.getImageUrl())));
            content.add(new JSONObject().set("text", enhancementPrompt()));

            JSONObject payload = new JSONObject();
            payload.set("model", getModel());
            JSONArray messages = new JSONArray();
            messages.add(new JSONObject().set("role", "user").set("content", content));
            payload.set("input", new JSONObject().set("messages", messages));
            payload.set("parameters", new JSONObject()
                    .set("n", 1)
                    .set("prompt_extend", true)
                    .set("watermark", false));

            JSONObject response = postJson(MULTIMODAL_ENDPOINT, payload, false);
            String image = firstGeneratedImage(response);
            if (StrUtil.isBlank(image)) {
                log.warn("Qwen image enhancement did not return an image");
                return ai.common.pojo.ImageEnhanceResult.builder().type("base64").data(null).build();
            }
            return ai.common.pojo.ImageEnhanceResult.builder()
                    .type(isHttpUrl(image) ? "url" : "base64")
                    .data(image)
                    .build();
        } catch (Exception e) {
            log.warn("Qwen image enhancement request failed: {}", e.getMessage());
            return ai.common.pojo.ImageEnhanceResult.builder().type("base64").data(null).build();
        }
    }

    @Override
    public AsrResult asr(File audio, AudioRequestParam param) {
        try {
            String audioUrl = resolveAudioUrl(audio, param);
            JSONObject payload = new JSONObject();
            payload.set("model", getModel());
            payload.set("input", new JSONObject().set("file_urls", new JSONArray().set(0, audioUrl)));
            JSONObject submitted = postJson(ASR_ENDPOINT, payload, true);
            JSONObject output = submitted.getJSONObject("output");
            String taskId = output == null ? null : output.getStr("task_id");
            if (StrUtil.isBlank(taskId)) {
                return failedAsr(null, "Qwen ASR did not return a task id");
            }
            return waitForAsr(taskId);
        } catch (Exception e) {
            log.warn("Qwen ASR request failed: {}", e.getMessage());
            return failedAsr(null, "Qwen ASR request failed");
        }
    }

    @Override
    public TTSResult tts(TTSRequestParam param) {
        if (param == null || StrUtil.isBlank(param.getText())) {
            return failedTts("Qwen TTS requires text");
        }
        try {
            String format = normalizeAudioFormat(param.getFormat());
            JSONObject input = new JSONObject().set("text", param.getText())
                    .set("voice", StrUtil.isBlank(param.getVoice()) ? "Cherry" : param.getVoice());
            JSONObject parameters = new JSONObject().set("response_format", format);
            if (param.getSample_rate() != null) {
                parameters.set("sample_rate", param.getSample_rate());
            }
            JSONObject payload = new JSONObject().set("model", getModel())
                    .set("input", input).set("parameters", parameters);
            JSONObject response = postJson(MULTIMODAL_ENDPOINT, payload, false);
            List<String> urls = collectUrls(response, "url", "audio", "audio_url");
            if (urls.isEmpty()) {
                return failedTts("Qwen TTS did not return audio");
            }
            String resultUrl = persistAudio(urls.get(0), format);
            TTSResult result = new TTSResult();
            result.setStatus(LagiGlobal.TTS_STATUS_SUCCESS);
            result.setResult(resultUrl);
            return result;
        } catch (Exception e) {
            log.warn("Qwen TTS request failed: {}", e.getMessage());
            return failedTts("Qwen TTS request failed");
        }
    }

    private AsrResult waitForAsr(String taskId) throws IOException {
        for (int attempt = 0; attempt < ASR_MAX_POLL_ATTEMPTS; attempt++) {
            JSONObject response = getJson(TASK_ENDPOINT + taskId, true);
            JSONObject output = response.getJSONObject("output");
            String status = output == null ? null : output.getStr("task_status");
            if ("SUCCEEDED".equalsIgnoreCase(status)) {
                String transcriptUrl = findFirstUrl(response, "transcription_url");
                String text = transcriptUrl == null ? null : extractTranscript(getJson(transcriptUrl, false));
                return StrUtil.isBlank(text)
                        ? failedAsr(taskId, "Qwen ASR completed without transcript")
                        : AsrResult.builder().task_id(taskId).result(text)
                        .status(LagiGlobal.ASR_STATUS_SUCCESS).message("success").build();
            }
            if ("FAILED".equalsIgnoreCase(status) || "CANCELED".equalsIgnoreCase(status)) {
                return failedAsr(taskId, "Qwen ASR task failed");
            }
            sleep();
        }
        return failedAsr(taskId, "Qwen ASR task timed out");
    }

    private String resolveAudioUrl(File audio, AudioRequestParam param) {
        if (param != null && isHttpUrl(param.getAudio_address())) {
            return param.getAudio_address();
        }
        if (audio == null || !audio.isFile()) {
            throw new RRException("Audio file does not exist");
        }
        if (universalOSS == null) {
            throw new RRException("Qwen ASR local audio requires a configured OSS provider");
        }
        return universalOSS.upload("qwen-asr/" + UUID.randomUUID() + "-" + audio.getName(), audio);
    }

    private String persistAudio(String url, String format) throws IOException {
        if (universalOSS == null) {
            return url;
        }
        File tempFile = File.createTempFile("qwen-tts-", "." + format);
        try {
            Request request = new Request.Builder().url(url).get().build();
            try (Response response = client.newCall(request).execute();
                 FileOutputStream output = new FileOutputStream(tempFile)) {
                if (!response.isSuccessful() || response.body() == null) {
                    throw new IOException("Unable to download Qwen TTS output");
                }
                output.write(response.body().bytes());
            }
            return universalOSS.upload("tts/" + tempFile.getName(), tempFile);
        } finally {
            if (tempFile.exists() && !tempFile.delete()) {
                log.debug("Unable to delete temporary Qwen TTS file");
            }
        }
    }

    private JSONObject postJson(String endpoint, JSONObject payload, boolean async) {
        Request.Builder builder = new Request.Builder().url(endpoint)
                .post(RequestBody.create(JSONUtil.toJsonStr(payload), JSON))
                .header("Authorization", "Bearer " + getApiKey());
        if (async) {
            builder.header("X-DashScope-Async", "enable");
        }
        return executeJson(builder.build());
    }

    private JSONObject getJson(String url, boolean authorized) {
        Request.Builder builder = new Request.Builder().url(url).get();
        if (authorized) {
            builder.header("Authorization", "Bearer " + getApiKey());
        }
        return executeJson(builder.build());
    }

    private JSONObject executeJson(Request request) {
        try (Response response = client.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.warn("Qwen multimodal request failed with HTTP {}: {}", response.code(), compactError(body));
                throw new RRException(response.code(), "Qwen multimodal request failed");
            }
            return JSONUtil.parseObj(body);
        } catch (IOException e) {
            log.warn("Qwen multimodal transport request failed: {}", e.toString());
            throw new RRException("Qwen multimodal request failed");
        }
    }

    private static String compactError(String body) {
        if (StrUtil.isBlank(body)) {
            return "<empty response>";
        }
        return body.length() <= 1_000 ? body : body.substring(0, 1_000) + "...";
    }

    private String toImageReference(String imageUrl) throws IOException {
        if (isHttpUrl(imageUrl) || imageUrl.startsWith("data:")) {
            return imageUrl;
        }
        File image = new File(imageUrl);
        if (!image.isFile()) {
            throw new IOException("Image file does not exist");
        }
        String mimeType = Files.probeContentType(image.toPath());
        if (StrUtil.isBlank(mimeType)) {
            mimeType = "image/jpeg";
        }
        return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(image.toPath()));
    }

    private String visionPrompt(FileRequest param) {
        if (param.getExtendParam() != null) {
            for (String key : new String[] {"prompt", "question", "text"}) {
                Object value = param.getExtendParam().get(key);
                if (value != null && StrUtil.isNotBlank(String.valueOf(value))) {
                    return String.valueOf(value);
                }
            }
        }
        return "请详细描述这张图片。";
    }

    private static String enhancementPrompt() {
        return "以输入图片为唯一参考进行高质量画质增强。严格保留原图的主体、人物身份、物体、"
                + "构图、比例、文字和颜色，不新增、不删除、不替换任何内容。改善清晰度、细节、"
                + "锐度、噪点和压缩伪影，输出自然真实的高质量图片。";
    }

    private static String firstGeneratedImage(JSONObject response) {
        JSONObject output = response.getJSONObject("output");
        if (output != null) {
            JSONArray choices = output.getJSONArray("choices");
            if (choices != null) {
                for (Object choiceValue : choices) {
                    if (!(choiceValue instanceof JSONObject)) {
                        continue;
                    }
                    JSONObject message = ((JSONObject) choiceValue).getJSONObject("message");
                    if (message == null) {
                        continue;
                    }
                    String image = firstContentImage(message.get("content"));
                    if (StrUtil.isNotBlank(image)) {
                        return image;
                    }
                }
            }
        }

        Object result = output == null ? response : output;
        List<String> values = collectStrings(result,
                "url", "image", "image_url", "b64_json", "base64", "base64_image");
        for (String value : values) {
            if (isHttpUrl(value) || value.startsWith("data:image/") || value.length() > 128) {
                return value;
            }
        }
        return null;
    }

    private static String firstContentImage(Object content) {
        if (content instanceof JSONObject) {
            return imageValue((JSONObject) content);
        }
        if (content instanceof JSONArray) {
            for (Object item : (JSONArray) content) {
                if (item instanceof JSONObject) {
                    String image = imageValue((JSONObject) item);
                    if (StrUtil.isNotBlank(image)) {
                        return image;
                    }
                }
            }
        }
        return null;
    }

    private static String imageValue(JSONObject content) {
        for (String key : new String[] {"image", "image_url", "url", "b64_json", "base64", "base64_image"}) {
            String value = content.getStr(key);
            if (StrUtil.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private String visionEndpoint() {
        return StrUtil.isBlank(getApiAddress()) ? VISION_ENDPOINT : getApiAddress();
    }

    private static String normalizeImageSize(String size) {
        return StrUtil.isBlank(size) ? "1328*1328" : size.replace('x', '*').replace('X', '*');
    }

    private static String normalizeAudioFormat(String format) {
        if ("wav".equalsIgnoreCase(format) || "pcm".equalsIgnoreCase(format) || "mp3".equalsIgnoreCase(format)) {
            return format.toLowerCase();
        }
        return "mp3";
    }

    private static String extractVisionText(JSONObject response) {
        JSONArray choices = response.getJSONArray("choices");
        if (choices == null || choices.isEmpty()) {
            return null;
        }
        JSONObject choice = choices.getJSONObject(0);
        JSONObject message = choice == null ? null : choice.getJSONObject("message");
        if (message == null) {
            return null;
        }
        Object content = message.get("content");
        if (content instanceof CharSequence) {
            return content.toString();
        }
        List<String> texts = collectStrings(content, "text");
        return texts.isEmpty() ? null : String.join("\n", texts);
    }

    private static String extractTranscript(JSONObject transcript) {
        List<String> texts = collectStrings(transcript, "text");
        return texts.isEmpty() ? null : String.join("\n", texts);
    }

    private static String findFirstUrl(Object node, String... keys) {
        List<String> urls = collectUrls(node, keys);
        return urls.isEmpty() ? null : urls.get(0);
    }

    private static List<String> collectUrls(Object node, String... keys) {
        List<String> values = collectStrings(node, keys);
        List<String> urls = new ArrayList<>();
        for (String value : values) {
            if (isHttpUrl(value)) {
                urls.add(value);
            }
        }
        return urls;
    }

    private static List<String> collectStrings(Object node, String... keys) {
        Set<String> values = new LinkedHashSet<>();
        collectStrings(node, values, keys);
        return new ArrayList<>(values);
    }

    private static void collectStrings(Object node, Set<String> values, String... keys) {
        if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            for (String key : object.keySet()) {
                Object value = object.get(key);
                for (String expected : keys) {
                    if (expected.equals(key) && value instanceof CharSequence
                            && StrUtil.isNotBlank(value.toString())) {
                        values.add(value.toString());
                    }
                }
                collectStrings(value, values, keys);
            }
        } else if (node instanceof JSONArray) {
            for (Object item : (JSONArray) node) {
                collectStrings(item, values, keys);
            }
        }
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

    private static void sleep() {
        try {
            Thread.sleep(TimeUnit.SECONDS.toMillis(2));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static AsrResult failedAsr(String taskId, String message) {
        return AsrResult.builder().task_id(taskId).status(LagiGlobal.ASR_STATUS_FAILURE).message(message).build();
    }

    private static TTSResult failedTts(String message) {
        TTSResult result = new TTSResult();
        result.setStatus(LagiGlobal.TTS_STATUS_FAILURE);
        result.setMessage(message);
        return result;
    }
}
