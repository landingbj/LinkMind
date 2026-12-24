package ai.utils;

import ai.common.pojo.Response;
import ai.common.utils.LRUCache;
import ai.config.ContextLoader;
import ai.llm.adapter.ILlmAdapter;
import ai.llm.adapter.impl.ProxyLlmAdapter;
import ai.manager.AIManager;
import ai.manager.LlmManager;
import ai.openai.utils.MultimodalTraceUtil;
import com.google.gson.Gson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class ApikeyUtil {
    private static final Gson gson = new Gson();
    private static final Logger logger = LoggerFactory.getLogger(ApikeyUtil.class);
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String SAAS_API_KEY_VALIDATE_PATH = "/saas/api/apikey/validate";
    private static final int DEFAULT_TIMEOUT_SECONDS = 30;
    private static final Boolean enableAuth = ContextLoader.configuration.getFunctions().getChat().getEnableAuth();
    private static final LRUCache<String, Boolean> invalidApiKey = new LRUCache<>(10000);
    private static final Map<String, String> modelKeyMap = new ConcurrentHashMap<>();

    static {
        AIManager<ILlmAdapter> llmAdapterAIManager = LlmManager.getInstance();
        for (ILlmAdapter adapter : llmAdapterAIManager.getAdapters()) {
            ProxyLlmAdapter proxyLlmAdapter = (ProxyLlmAdapter) adapter;
            if (proxyLlmAdapter == null || proxyLlmAdapter.getApiKey() == null || proxyLlmAdapter.getModel() == null) {
                continue;
            }
            putModelKey(proxyLlmAdapter.getModel(), proxyLlmAdapter.getApiKey());
        }
    }

    public static void putModelKey(String model, String apiKey) {
        modelKeyMap.put(model, apiKey);
    }

    public static String getModelKey(String model) {
        return modelKeyMap.get(model);
    }

    public static String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String apiKey = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return apiKey.isEmpty() ? null : apiKey;
    }

    public static boolean isApiKeyValid(String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return false;
        }
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", BEARER_PREFIX + apiKey.trim());
        boolean result = false;
        try {
            String json = OkHttpUtil.post(AiGlobal.SAAS_URL + "/isApiKeyValid", headers, new HashMap<>(), "", DEFAULT_TIMEOUT_SECONDS);
            Response response = gson.fromJson(json, Response.class);
            if (response != null && "success".equals(response.getStatus())) {
                result = true;
            }
        } catch (Exception e) {
            logger.error("Landing Apikey check error", e);
        }
        return result;
    }

    private static final LRUCache<String, ApiKeyValidationResponse.LandingKeyState> landingKeyCache =
            new LRUCache<>(1000);

    /**
     * Whether the key belongs to LinkMind SaaS. This deliberately returns true
     * for a known-but-disabled SaaS key too, so it cannot fall through to a
     * direct-provider/BYOK route.
     */
    public static boolean isLandingKey(String apiKey) {
        ApiKeyValidationResponse.LandingKeyState state = resolveLandingKeyState(apiKey);
        return state == ApiKeyValidationResponse.LandingKeyState.ACTIVE
                || state == ApiKeyValidationResponse.LandingKeyState.INACTIVE;
    }

    /** Returns true only for a LinkMind SaaS key that SaaS currently enables. */
    public static boolean isActiveLandingKey(String apiKey) {
        return resolveLandingKeyState(apiKey) == ApiKeyValidationResponse.LandingKeyState.ACTIVE;
    }

    /**
     * The asynchronous billing response calls this as soon as a charge makes
     * the account non-positive. Subsequent requests are rejected from memory,
     * without another model call or a synchronous SaaS round trip.
     */
    public static void markLandingKeyInactive(String apiKey) {
        String normalized = normalizeApiKey(apiKey);
        if (normalized != null) {
            landingKeyCache.put(normalized, ApiKeyValidationResponse.LandingKeyState.INACTIVE);
        }
    }

    public static boolean validateModelApiKey(String apiKey) {
        if (!enableAuth) {
            return true;
        }
        return doValidateModelApiKey(apiKey);
    }

    private static boolean doValidateModelApiKey(String apiKey) {
        return resolveLandingKeyState(apiKey) == ApiKeyValidationResponse.LandingKeyState.ACTIVE;
    }

    private static ApiKeyValidationResponse.LandingKeyState resolveLandingKeyState(String apiKey) {
        String normalized = normalizeApiKey(apiKey);
        if (normalized == null) {
            return ApiKeyValidationResponse.LandingKeyState.UNKNOWN;
        }
        ApiKeyValidationResponse.LandingKeyState cached = landingKeyCache.get(normalized);
        if (cached != null) {
            return cached;
        }
        Map<String, String> requestBody = new HashMap<>();
        requestBody.put("apiKey", normalized);
        String jsonBody = gson.toJson(requestBody);
        try {
            MultimodalTraceUtil.logCurrentEvent("saas-key-validation-dispatch", AiGlobal.SAAS_URL + SAAS_API_KEY_VALIDATE_PATH, null);
            String json = OkHttpUtil.post(AiGlobal.SAAS_URL + SAAS_API_KEY_VALIDATE_PATH, new HashMap<>(), new HashMap<>(), jsonBody, DEFAULT_TIMEOUT_SECONDS);
            Response response = gson.fromJson(json, Response.class);
            ApiKeyValidationResponse.LandingKeyState state = ApiKeyValidationResponse.landingKeyState(response);
            MultimodalTraceUtil.logCurrentEvent("saas-key-validation-result", AiGlobal.SAAS_URL + SAAS_API_KEY_VALIDATE_PATH,
                    state.name().toLowerCase());
            if (state == ApiKeyValidationResponse.LandingKeyState.ACTIVE
                    || state == ApiKeyValidationResponse.LandingKeyState.INACTIVE) {
                landingKeyCache.put(normalized, state);
            }
            return state;
        } catch (Exception e) {
            MultimodalTraceUtil.logCurrentEvent("saas-key-validation-error", AiGlobal.SAAS_URL + SAAS_API_KEY_VALIDATE_PATH,
                    e.getClass().getSimpleName());
            logger.error("ApiKey validate api check error", e);
            return ApiKeyValidationResponse.LandingKeyState.UNKNOWN;
        }
    }

    private static String normalizeApiKey(String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return null;
        }
        return apiKey.trim();
    }

    public static List<String> filterInvalidApiKey(List<String> apiKeyList) {
        return apiKeyList.stream().filter(key -> !isInvalidApiKey(key)).collect(Collectors.toList());
    }

    public static List<String> listInvalidApiKeys(List<String> apiKeyList) {
        return apiKeyList.stream().filter(ApikeyUtil::isInvalidApiKey).collect(Collectors.toList());
    }

    public static boolean isInvalidApiKey(String apiKey) {
        return invalidApiKey.get(apiKey) != null;
    }

    public static void saveInvalidApiKey(String apiKey) {
        invalidApiKey.put(apiKey, true);
    }

    public static void removeInvalidApiKey(String apiKey) {
        invalidApiKey.remove(apiKey);
    }
}
