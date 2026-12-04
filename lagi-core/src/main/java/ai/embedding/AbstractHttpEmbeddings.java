package ai.embedding;

import com.google.gson.Gson;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public abstract class AbstractHttpEmbeddings extends AbstractEmbeddings {

    private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");

    protected final Gson gson = new Gson();
    protected final OkHttpClient httpClient;

    protected AbstractHttpEmbeddings() {
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    protected AbstractHttpEmbeddings(OkHttpClient httpClient) {
        this.httpClient = httpClient;
    }

    /**
     * Executes a JSON POST request and maps non-2xx or I/O failures into {@link ai.common.exception.UpstreamProviderException}.
     */
    protected <T> T executeJsonPost(String url, Map<String, String> headers, Object requestPayload, Class<T> responseType) {
        String jsonBody = gson.toJson(requestPayload);
        Request.Builder builder = new Request.Builder()
                .url(url)
                .post(RequestBody.create(jsonBody, JSON_MEDIA_TYPE));
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    builder.addHeader(entry.getKey(), entry.getValue());
                }
            }
        }
        try (Response response = httpClient.newCall(builder.build()).execute()) {
            if (!response.isSuccessful()) {
                throw toUpstreamException(response.code(), null);
            }
            if (response.body() == null) {
                throw toUpstreamException(502, null);
            }
            String bodyText = response.body().string();
            return gson.fromJson(bodyText, responseType);
        } catch (IOException e) {
            throw toIoUpstreamException(e);
        }
    }
}
