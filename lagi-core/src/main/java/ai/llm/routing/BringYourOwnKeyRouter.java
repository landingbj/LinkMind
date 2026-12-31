package ai.llm.routing;

import ai.common.ModelService;
import ai.llm.adapter.ILlmAdapter;
import ai.llm.adapter.impl.LandingAdapter;
import ai.llm.adapter.impl.ProxyLlmAdapter;
import ai.manager.LlmManager;
import cn.hutool.core.util.StrUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds a deterministic, configuration-led model catalogue for the three
 * inbound credential paths. Provider prefixes are part of the public model
 * identity: {@code OpenAI/gpt-4o} and {@code OpenAICompatible/gpt-4o} never
 * collapse into one route merely because their native model strings match.
 */
public final class BringYourOwnKeyRouter {
    public enum Scope { LOCAL, CLOUD, UPSTREAM, NEXROUTER_CLOUD }

    private static final Logger log = LoggerFactory.getLogger(BringYourOwnKeyRouter.class);
    private static final String NEXROUTER_OPENAI_TYPE = "NexrouterOpenAI";
    private static final String NEXROUTER_OPENAI_BACKEND = "chatgpt-nexrouter";

    private BringYourOwnKeyRouter() {
    }

    /** The public ID of a configured non-Landing model. */
    public static String publicId(ModelService service, String model) {
        if (!(service instanceof ILlmAdapter) || StrUtil.isBlank(service.getType())
                || isLandingAdapter((ILlmAdapter) service)) {
            return model;
        }
        return service.getType().trim() + "/" + model;
    }

    /**
     * Ordered model catalogue used for discovery and routing. Entries are
     * already registered chat models, so disabled or non-chat configuration
     * does not become reachable simply by providing a caller key.
     */
    public static Map<String, ILlmAdapter> routes(Scope scope, String cloudBackend) {
        Map<String, ILlmAdapter> result = new LinkedHashMap<String, ILlmAdapter>();
        for (ILlmAdapter adapter : LlmManager.getInstance().getAllAdapters()) {
            if (!(adapter instanceof ModelService)) {
                continue;
            }
            ModelService service = (ModelService) adapter;
            if (Boolean.FALSE.equals(service.getEnable()) || StrUtil.isBlank(service.getModel())) {
                continue;
            }
            boolean nexrouterCloud = isNexrouterCloudModel(service);
            if (scope == Scope.NEXROUTER_CLOUD && !nexrouterCloud) {
                continue;
            }
            if (scope != Scope.NEXROUTER_CLOUD && isNexrouterOpenAi(service)) {
                continue;
            }
            boolean cloud = isLandingAdapter(adapter);
            if (cloud && StrUtil.isNotBlank(cloudBackend)
                    && !cloudBackend.trim().equals(service.getBackend())) {
                continue;
            }
            if (scope == Scope.CLOUD && !cloud) {
                continue;
            }
            if (scope == Scope.UPSTREAM && cloud) {
                continue;
            }
            // An lmk_ caller may use only a box-owned upstream credential or
            // a Landing route for which this box owns a cloud SaaS key.  Do
            // not advertise configured-but-unusable provider entries merely
            // because a normal BYOK caller could use them.
            if (scope == Scope.LOCAL && configuredKey(service) == null) {
                continue;
            }
            String id = publicId(service, service.getModel());
            ILlmAdapter existing = result.putIfAbsent(id, adapter);
            // Local private providers deliberately beat a same-name cloud
            // alias. The provider-qualified ID remains available either way.
            if (scope == Scope.LOCAL && existing != null
                    && isLandingAdapter(existing) && !cloud) {
                result.put(id, adapter);
            }
        }
        return result;
    }

    /** Returns the configured upstream adapter for a provider-qualified ID. */
    public static ILlmAdapter upstream(String model) {
        Route route = findRoute(routes(Scope.UPSTREAM, null), model, false);
        return route == null ? null : route.adapter;
    }

    /** Resolves a SaaS cloud alias to its configured Nexrouter adapter. */
    public static ILlmAdapter upstreamForCloudAlias(String model) {
        if (StrUtil.isBlank(model)) {
            return null;
        }
        String requested = model.trim();
        Route route = findRoute(nexrouterCloudRoutes(), requested, true);
        if (route != null) {
            return route.adapter;
        }
        return upstream(requested);
    }

    public static boolean isNexrouterOpenAi(ModelService service) {
        return service != null && (NEXROUTER_OPENAI_TYPE.equalsIgnoreCase(service.getType())
                || NEXROUTER_OPENAI_BACKEND.equalsIgnoreCase(service.getBackend()));
    }

    public static boolean isNexrouterCloudModel(ModelService service) {
        if (service == null) {
            return false;
        }
        if (isNexrouterOpenAi(service)) {
            return true;
        }
        String apiAddress = StrUtil.trimToEmpty(service.getApiAddress()).toLowerCase(Locale.ROOT);
        return apiAddress.startsWith("https://api.nexrouter.ai/")
                || apiAddress.startsWith("http://api.nexrouter.ai/");
    }

    private static String nexrouterCloudAlias(ModelService service, String model) {
        String provider = isNexrouterOpenAi(service) ? "OpenAI" : StrUtil.trimToEmpty(service.getType());
        return StrUtil.isBlank(provider) ? model : provider + "/" + model;
    }

    /** Public provider aliases for every model configured against Nexrouter. */
    private static Map<String, ILlmAdapter> nexrouterCloudRoutes() {
        Map<String, ILlmAdapter> result = new LinkedHashMap<String, ILlmAdapter>();
        for (ILlmAdapter adapter : routes(Scope.NEXROUTER_CLOUD, null).values()) {
            if (adapter instanceof ModelService) {
                ModelService service = (ModelService) adapter;
                String model = nativeModel(adapter);
                if (StrUtil.isNotBlank(model)) {
                    result.put(nexrouterCloudAlias(service, model), adapter);
                }
            }
        }
        return result;
    }

    private static Map<String, ILlmAdapter> configuredCloudRoutes(String cloudBackend) {
        Map<String, ILlmAdapter> result = new LinkedHashMap<String, ILlmAdapter>(routes(Scope.CLOUD, cloudBackend));
        result.putAll(nexrouterCloudRoutes());
        return result;
    }

    /** Cloud catalogue exposed to a SaaS key. */
    public static Set<String> configuredCloudModels(String cloudBackend) {
        return withUniqueRawAliases(configuredCloudRoutes(cloudBackend));
    }

    /** Direct-provider catalogue exposed to a caller-owned vendor key. */
    public static Set<String> configuredDirectModels() {
        return withUniqueRawAliases(routes(Scope.UPSTREAM, null));
    }

    /** Legacy unauthenticated discovery view, with safe unique raw aliases. */
    public static Set<String> configuredModels() {
        Map<String, ILlmAdapter> all = new LinkedHashMap<String, ILlmAdapter>();
        all.putAll(routes(Scope.CLOUD, null));
        all.putAll(routes(Scope.UPSTREAM, null));
        return withUniqueRawAliases(all);
    }

    /** Model view for an lmk_ key: local providers plus configured cloud fallbacks. */
    public static Set<String> configuredLocalKeyModels(String cloudBackend) {
        Map<String, ILlmAdapter> all = new LinkedHashMap<String, ILlmAdapter>();
        all.putAll(routes(Scope.LOCAL, cloudBackend));
        return withUniqueRawAliases(all);
    }

    /**
     * Resolves an unprefixed legacy cloud name or a provider-qualified cloud
     * ID. An unprefixed duplicate is intentionally rejected rather than sent
     * to an arbitrary platform.
     */
    public static String resolveCloudModelAlias(String model) {
        return resolveCloudModelAlias(model, null);
    }

    public static String resolveCloudModelAlias(String model, String cloudBackend) {
        Route route = findRoute(configuredCloudRoutes(cloudBackend), model, true);
        return route == null ? null : route.publicId;
    }

    /** Returns the internal registration key for a Nexrouter cloud route. */
    public static String resolveNexrouterRegistrationId(String model) {
        if (StrUtil.isBlank(model)) {
            return null;
        }
        String requested = model.trim();
        Route route = findRoute(nexrouterCloudRoutes(), requested, true);
        ILlmAdapter adapter = route == null ? null : route.adapter;
        if (!(adapter instanceof ModelService)) {
            return null;
        }
        ModelService service = (ModelService) adapter;
        if (StrUtil.isBlank(service.getModel())) {
            return null;
        }
        String modelName = service.getModel().trim();
        String[] registrationIds = new String[] {
                StrUtil.isBlank(service.getBackend()) ? null : service.getBackend().trim() + "/" + modelName,
                NEXROUTER_OPENAI_BACKEND + "/" + modelName,
                NEXROUTER_OPENAI_TYPE + "/" + modelName,
                modelName
        };
        LlmManager manager = LlmManager.getInstance();
        for (String registrationId : registrationIds) {
            if (registrationId != null && manager.getAdapter(registrationId) == adapter) {
                return registrationId;
            }
        }
        log.warn("Nexrouter model {} is active but its registration key could not be resolved; backend={}",
                modelName, service.getBackend());
        return null;
    }

    /** Returns the configured box-to-cloud SaaS key for the selected cloud model. */
    public static String resolveConfiguredCloudApiKey(String cloudModel) {
        return resolveConfiguredCloudApiKey(cloudModel, null);
    }

    public static String resolveConfiguredCloudApiKey(String cloudModel, String cloudBackend) {
        Route route = findRoute(routes(Scope.CLOUD, cloudBackend), cloudModel, false);
        return route == null ? null : configuredKey((ModelService) route.adapter);
    }

    /**
     * Returns the native configured model for a local-provider route only
     * when the box actually owns a usable provider credential.
     */
    public static String resolveConfiguredDirectModel(String model) {
        Route route = findRoute(routes(Scope.UPSTREAM, null), model, true);
        if (route == null || configuredKey((ModelService) route.adapter) == null) {
            return null;
        }
        return route.nativeModel;
    }

    public static boolean hasConfiguredDirectBackend(String model) {
        return resolveConfiguredDirectModel(model) != null;
    }

    /**
     * A provider-qualified cloud alias belongs to LinkMind SaaS and must not
     * be reinterpreted as an upstream BYOK model.
     */
    public static boolean isConfiguredCloudModel(String model) {
        if (StrUtil.isBlank(model)) {
            return false;
        }
        return findRoute(configuredCloudRoutes(null), model, true) != null;
    }

    public static Decision resolve(String model, String apiKey) {
        if (StrUtil.isBlank(model) || StrUtil.isBlank(apiKey)) {
            return Decision.notApplicable();
        }
        // SaaS-key admission happens before this method in LlmApiServlet.
        // Therefore a configured Landing alias must not reserve the same
        // Provider/model from a caller-owned vendor key: the first migration
        // step (BYOK) remains usable while the second (SaaS) is enabled.
        Route route = findRoute(routes(Scope.UPSTREAM, null), model, true);
        return route == null ? Decision.notApplicable() : Decision.direct(route.nativeModel, route.publicId);
    }

    /** Retained for focused adapter unit tests and compatibility callers. */
    public static Decision resolve(String model, String apiKey, ILlmAdapter adapter) {
        if (StrUtil.isBlank(model) || StrUtil.isBlank(apiKey) || adapter == null
                || model.indexOf('/') >= 0
                || !isDirectProviderAdapter(adapter)) {
            return Decision.notApplicable();
        }
        String nativeModel = adapter instanceof ModelService ? ((ModelService) adapter).getModel() : model;
        return Decision.direct(StrUtil.isBlank(nativeModel) ? model : nativeModel, model);
    }

    /** Every enabled non-Landing chat adapter can receive a per-request BYOK. */
    public static boolean isDirectProviderAdapter(ILlmAdapter adapter) {
        return adapter instanceof ModelService && !isLandingAdapter(adapter);
    }

    public static boolean isLandingAdapter(ILlmAdapter adapter) {
        return unwrap(adapter) instanceof LandingAdapter;
    }

    /** Returns one usable configured credential without exposing it to callers. */
    public static String configuredKey(ModelService service) {
        if (service == null) {
            return null;
        }
        if (hasUsableKey(service.getApiKey())) {
            return service.getApiKey().trim();
        }
        if (service.getApiKeys() != null) {
            for (String key : service.getApiKeys()) {
                if (hasUsableKey(key)) {
                    return key.trim();
                }
            }
        }
        return null;
    }

    public static boolean hasUsableKey(String key) {
        return StrUtil.isNotBlank(key) && !key.trim().regionMatches(true, 0, "you", 0, 3)
                && !key.trim().startsWith("${");
    }

    private static Set<String> withUniqueRawAliases(Map<String, ILlmAdapter> routes) {
        Set<String> result = new LinkedHashSet<String>(routes.keySet());
        Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        for (String id : routes.keySet()) {
            String raw = rawModel(id);
            counts.put(raw, counts.containsKey(raw) ? counts.get(raw) + 1 : 1);
        }
        for (String id : routes.keySet()) {
            String raw = rawModel(id);
            if (counts.get(raw) == 1) {
                result.add(raw);
            }
        }
        return result;
    }

    private static Route findRoute(Map<String, ILlmAdapter> routes, String model, boolean allowRawAlias) {
        if (StrUtil.isBlank(model)) {
            return null;
        }
        String requested = model.trim();
        for (Map.Entry<String, ILlmAdapter> entry : routes.entrySet()) {
            if (entry.getKey().equals(requested)) {
                return new Route(entry.getKey(), nativeModel(entry.getValue()), entry.getValue());
            }
        }
        int slash = requested.indexOf('/');
        if (slash >= 0) {
            // Provider case is cosmetic; the native model ID is not.
            for (Map.Entry<String, ILlmAdapter> entry : routes.entrySet()) {
                String id = entry.getKey();
                int idSlash = id.indexOf('/');
                if (idSlash == slash && id.regionMatches(true, 0, requested, 0, slash)
                        && id.substring(slash).equals(requested.substring(slash))) {
                    return new Route(id, nativeModel(entry.getValue()), entry.getValue());
                }
            }
            return null;
        }
        if (!allowRawAlias) {
            return null;
        }
        Route matched = null;
        for (Map.Entry<String, ILlmAdapter> entry : routes.entrySet()) {
            if (!requested.equals(rawModel(entry.getKey()))) {
                continue;
            }
            Route candidate = new Route(entry.getKey(), nativeModel(entry.getValue()), entry.getValue());
            if (matched != null && !matched.publicId.equals(candidate.publicId)) {
                return null;
            }
            matched = candidate;
        }
        return matched;
    }

    private static String rawModel(String publicId) {
        int slash = publicId.indexOf('/');
        return slash >= 0 ? publicId.substring(slash + 1) : publicId;
    }

    private static String nativeModel(ILlmAdapter adapter) {
        return adapter instanceof ModelService ? ((ModelService) adapter).getModel() : null;
    }

    private static ILlmAdapter unwrap(ILlmAdapter adapter) {
        return adapter instanceof ProxyLlmAdapter ? ((ProxyLlmAdapter) adapter).getLlmAdapter() : adapter;
    }

    private static final class Route {
        private final String publicId;
        private final String nativeModel;
        private final ILlmAdapter adapter;

        private Route(String publicId, String nativeModel, ILlmAdapter adapter) {
            this.publicId = publicId;
            this.nativeModel = nativeModel;
            this.adapter = adapter;
        }
    }

    public static final class Decision {
        private final boolean direct;
        private final String resolvedModel;
        private final String publicModel;

        private Decision(boolean direct, String resolvedModel, String publicModel) {
            this.direct = direct;
            this.resolvedModel = resolvedModel;
            this.publicModel = publicModel;
        }

        private static Decision direct(String resolvedModel, String publicModel) {
            return new Decision(true, resolvedModel, publicModel);
        }

        public static Decision notApplicable() {
            return new Decision(false, null, null);
        }

        public boolean isDirect() {
            return direct;
        }

        /** Native model ID understood by the selected configured adapter. */
        public String getResolvedModel() {
            return resolvedModel;
        }

        /** Provider-qualified configured ID selected for the request. */
        public String getPublicModel() {
            return publicModel;
        }
    }
}
