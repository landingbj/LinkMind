package ai.llm.service;

import ai.utils.AiGlobal;
import ai.utils.OkHttpUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable billing-model snapshot populated only while configured models are
 * registered. Request handling only reads this in-memory snapshot.
 */
@Slf4j
public final class BillingModelRegistry {
    private static final String BILLABLE_MODELS_URL = AiGlobal.SAAS_URL + "/saas/api/apikey/listBillableModelInfo";
    private static final Gson GSON = new Gson();
    private static final Type MODEL_INFO_LIST = new TypeToken<List<BillableModelInfo>>() { }.getType();

    private static volatile BillingSnapshot snapshot = BillingSnapshot.empty();

    private BillingModelRegistry() {
    }

    /**
     * Fetches one snapshot from SaaS. It is called during model registration,
     * never from the model invocation path.
     */
    public static boolean refreshFromSaas() {
        try {
            String response = OkHttpUtil.get(BILLABLE_MODELS_URL);
            List<BillableModelInfo> modelInfos = GSON.fromJson(response, MODEL_INFO_LIST);
            Map<Integer, BillingModel> refreshed = new HashMap<Integer, BillingModel>();
            if (modelInfos != null) {
                for (BillableModelInfo info : modelInfos) {
                    BillingModel model = BillingModel.from(info);
                    if (model != null) {
                        refreshed.put(model.getModelId(), model);
                    }
                }
            }
            snapshot = BillingSnapshot.from(refreshed.values());
            log.info("Billing model snapshot loaded during registration: {} model IDs, {} identifiers",
                    refreshed.size(), snapshot.getIdentifierCount());
            return true;
        } catch (IOException | RuntimeException e) {
            snapshot = BillingSnapshot.empty();
            log.error("Billing model snapshot unavailable; SaaS-key requests will be rejected until models are registered again", e);
            return false;
        }
    }

    public static boolean isBillable(String modelName) {
        return resolve(modelName) != null;
    }

    /**
     * Resolves a model from the configured request model first, then from the
     * provider response model if the request name is not present in the
     * registration snapshot. Exact database names take precedence over aliases.
     */
    public static BillingModel resolve(String requestModelName, String responseModelName) {
        BillingModel resolved = snapshot.resolve(requestModelName);
        return resolved != null ? resolved : snapshot.resolve(responseModelName);
    }

    public static BillingModel resolve(String modelName) {
        return snapshot.resolve(modelName);
    }

    public static BillingModel resolveById(Integer modelId) {
        return modelId == null ? null : snapshot.getById(modelId);
    }

    public static boolean isSnapshotAvailable() {
        return snapshot.isAvailable();
    }

    public static void logUnbillableConfiguredModels(Collection<String> modelNames) {
        if (!snapshot.isAvailable() || modelNames == null || modelNames.isEmpty()) {
            return;
        }
        Set<String> unavailable = new LinkedHashSet<String>();
        for (String modelName : modelNames) {
            if (trimToNull(modelName) != null && resolve(modelName) == null) {
                unavailable.add(modelName.trim());
            }
        }
        if (!unavailable.isEmpty()) {
            log.warn("Configured models are not enabled for SaaS billing and will be rejected for SaaS keys: {}", unavailable);
        }
    }

    static void replaceSnapshotForTest(Collection<String> modelNames) {
        Map<Integer, BillingModel> replacement = new HashMap<Integer, BillingModel>();
        int id = 1;
        if (modelNames != null) {
            for (String modelName : modelNames) {
                String normalized = trimToNull(modelName);
                if (normalized != null) {
                    replacement.put(id, new BillingModel(id, "test", normalized));
                    id++;
                }
            }
        }
        snapshot = BillingSnapshot.from(replacement.values());
    }

    static void replaceSnapshotForTest(BillingModel... models) {
        Map<Integer, BillingModel> replacement = new HashMap<Integer, BillingModel>();
        if (models != null) {
            for (BillingModel model : models) {
                if (model != null) {
                    replacement.put(model.getModelId(), model);
                }
            }
        }
        snapshot = BillingSnapshot.from(replacement.values());
    }

    static void clearSnapshotForTest() {
        snapshot = BillingSnapshot.empty();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static final class BillingModel {
        private final int modelId;
        private final String provider;
        private final String modelName;

        private BillingModel(int modelId, String provider, String modelName) {
            this.modelId = modelId;
            this.provider = provider;
            this.modelName = modelName;
        }

        public static BillingModel of(int modelId, String provider, String modelName) {
            String normalizedName = trimToNull(modelName);
            if (modelId <= 0 || normalizedName == null) {
                throw new IllegalArgumentException("modelId and modelName are required");
            }
            return new BillingModel(modelId, trimToNull(provider), normalizedName);
        }

        private static BillingModel from(BillableModelInfo info) {
            if (info == null || info.id == null) {
                return null;
            }
            String normalizedName = trimToNull(info.modelName);
            if (info.id <= 0 || normalizedName == null) {
                return null;
            }
            return new BillingModel(info.id, trimToNull(info.provider), normalizedName);
        }

        public int getModelId() {
            return modelId;
        }

        public String getProvider() {
            return provider;
        }

        public String getModelName() {
            return modelName;
        }
    }

    private static final class BillingSnapshot {
        private final Map<Integer, BillingModel> byId;
        private final Map<String, BillingModel> exactNames;
        private final Map<String, BillingModel> aliases;
        private final boolean available;

        private BillingSnapshot(Map<Integer, BillingModel> byId, Map<String, BillingModel> exactNames,
                                Map<String, BillingModel> aliases, boolean available) {
            this.byId = byId;
            this.exactNames = exactNames;
            this.aliases = aliases;
            this.available = available;
        }

        private static BillingSnapshot empty() {
            return new BillingSnapshot(Collections.<Integer, BillingModel>emptyMap(),
                    Collections.<String, BillingModel>emptyMap(), Collections.<String, BillingModel>emptyMap(), false);
        }

        private static BillingSnapshot from(Collection<BillingModel> models) {
            Map<Integer, BillingModel> byId = new HashMap<Integer, BillingModel>();
            Map<String, BillingModel> exactNames = new HashMap<String, BillingModel>();
            Map<String, BillingModel> aliases = new HashMap<String, BillingModel>();
            Set<String> ambiguousExactNames = new LinkedHashSet<String>();
            Set<String> ambiguousAliases = new LinkedHashSet<String>();
            if (models != null) {
                for (BillingModel model : models) {
                    if (model == null) {
                        continue;
                    }
                    byId.put(model.getModelId(), model);
                    addUnique(exactNames, ambiguousExactNames, model.getModelName(), model);
                    addAlias(aliases, ambiguousAliases, model.getModelName(), model);
                    int slash = model.getModelName().indexOf('/');
                    if (slash >= 0 && slash < model.getModelName().length() - 1) {
                        addAlias(aliases, ambiguousAliases, model.getModelName().substring(slash + 1), model);
                    } else if (model.getProvider() != null) {
                        addAlias(aliases, ambiguousAliases, model.getProvider() + "/" + model.getModelName(), model);
                    }
                }
            }
            return new BillingSnapshot(Collections.unmodifiableMap(byId),
                    Collections.unmodifiableMap(exactNames), Collections.unmodifiableMap(aliases), true);
        }

        private static void addAlias(Map<String, BillingModel> values, Set<String> ambiguous, String key,
                                     BillingModel candidate) {
            addUnique(values, ambiguous, key, candidate);
        }

        private static void addUnique(Map<String, BillingModel> values, Set<String> ambiguous, String key,
                                      BillingModel candidate) {
            String normalizedKey = trimToNull(key);
            if (normalizedKey == null || ambiguous.contains(normalizedKey)) {
                return;
            }
            BillingModel current = values.get(normalizedKey);
            if (current == null || current.getModelId() == candidate.getModelId()) {
                values.put(normalizedKey, candidate);
                return;
            }
            values.remove(normalizedKey);
            ambiguous.add(normalizedKey);
        }

        private BillingModel resolve(String modelName) {
            String normalizedName = trimToNull(modelName);
            if (!available || normalizedName == null) {
                return null;
            }
            BillingModel exact = exactNames.get(normalizedName);
            return exact != null ? exact : aliases.get(normalizedName);
        }

        private BillingModel getById(int modelId) {
            return byId.get(modelId);
        }

        private boolean isAvailable() {
            return available;
        }

        private int getIdentifierCount() {
            return exactNames.size() + aliases.size();
        }
    }

    private static final class BillableModelInfo {
        private Integer id;
        private String provider;
        private String modelName;
    }
}
