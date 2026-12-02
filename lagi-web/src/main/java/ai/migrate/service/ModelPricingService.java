package ai.migrate.service;

import ai.sevice.CookieService;
import ai.servlet.dto.LoginRequest;
import ai.utils.AiGlobal;
import ai.utils.OkHttpUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;

/** Server-side proxy for SaaS billing-price administration. */
public class ModelPricingService {
    private static final String PRICING_API = AiGlobal.SAAS_URL + "/saas/api/apikey/";

    public RemoteResponse authorization(LoginRequest credentials) throws IOException {
        return invoke("listModelPricing", credentials, new JsonObject());
    }

    public RemoteResponse list(LoginRequest credentials, String provider, String modelName, int page, int pageSize) throws IOException {
        JsonObject body = new JsonObject();
        addOptional(body, "provider", provider);
        addOptional(body, "modelName", modelName);
        body.addProperty("page", page);
        body.addProperty("pageSize", pageSize);
        return invoke("listModelPricing", credentials, body);
    }

    public RemoteResponse models(LoginRequest credentials, String provider) throws IOException {
        JsonObject body = new JsonObject();
        addOptional(body, "provider", provider);
        return invoke("listPricingModels", credentials, body);
    }

    public RemoteResponse save(LoginRequest credentials, JsonObject pricing) throws IOException {
        JsonObject body = new JsonObject();
        body.add("pricing", pricing == null ? new JsonObject() : pricing);
        return invoke("saveModelPricing", credentials, body);
    }

    public RemoteResponse delete(LoginRequest credentials, JsonObject payload) throws IOException {
        return invoke("deleteModelPricing", credentials, payload == null ? new JsonObject() : payload);
    }

    private RemoteResponse invoke(String action, LoginRequest credentials, JsonObject body) throws IOException {
        if (credentials == null || isBlank(credentials.getUsername()) || isBlank(credentials.getPassword())) {
            return new RemoteResponse(401, "{\"error\":\"login is required\"}");
        }
        body.addProperty("username", credentials.getUsername());
        body.addProperty("password", credentials.getPassword());
        OkHttpUtil.HttpPostResult response = OkHttpUtil.postJsonWithStatus(PRICING_API + action, body.toString(), 30);
        return new RemoteResponse(response.getCode(), response.getBody());
    }

    public static JsonObject parseJsonObject(String json) {
        JsonElement parsed = new JsonParser().parse(json == null || json.trim().isEmpty() ? "{}" : json);
        return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
    }

    private static void addOptional(JsonObject body, String name, String value) {
        if (!isBlank(value)) {
            body.addProperty(name, value.trim());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static final class RemoteResponse {
        private final int statusCode;
        private final String body;

        public RemoteResponse(int statusCode, String body) {
            this.statusCode = statusCode;
            this.body = body == null || body.trim().isEmpty() ? "{}" : body;
        }

        public int getStatusCode() { return statusCode; }
        public String getBody() { return body; }
    }
}
