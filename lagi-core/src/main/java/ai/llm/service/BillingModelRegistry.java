package ai.llm.service;

import ai.utils.AiGlobal;
import ai.utils.ModelNameUtil;
import ai.utils.OkHttpUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable billing-model snapshot populated only while configured models are
 * registered. Request handling only reads this in-memory set.
 */
@Slf4j
public final class BillingModelRegistry {
    private static final String BILLABLE_MODELS_URL = AiGlobal.SAAS_URL + "/saas/api/apikey/listBillableModelInfo";
    private static final Gson GSON = new Gson();
    private static final Type MODEL_INFO_LIST = new TypeToken<List<BillableModelInfo>>() { }.getType();

    private static volatile Set<String> billableModels = Collections.emptySet();
    private static volatile boolean snapshotAvailable;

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
            Set<String> refreshed = new LinkedHashSet<String>();
            if (modelInfos != null) {
                for (BillableModelInfo info : modelInfos) {
                    String modelName = normalize(info == null ? null : info.modelName);
                    if (modelName != null) {
                        refreshed.add(modelName);
                    }
                }
            }
            billableModels = Collections.unmodifiableSet(refreshed);
            snapshotAvailable = true;
            log.info("Billing model snapshot loaded during registration: {} models", refreshed.size());
            return true;
        } catch (IOException | RuntimeException e) {
            billableModels = Collections.emptySet();
            snapshotAvailable = false;
            log.error("Billing model snapshot unavailable; SaaS-key requests will be rejected until models are registered again", e);
            return false;
        }
    }

    public static boolean isBillable(String modelName) {
        String normalized = resolveBillableModelName(modelName);
        return snapshotAvailable && normalized != null && billableModels.contains(normalized);
    }

    /**
     * Returns the model name used by the SaaS pricing table. Provider prefixes
     * are routing details and must not be sent in a usage event.
     */
    public static String resolveBillableModelName(String modelName) {
        return normalize(modelName);
    }

    public static boolean isSnapshotAvailable() {
        return snapshotAvailable;
    }

    public static void logUnbillableConfiguredModels(Collection<String> modelNames) {
        if (!snapshotAvailable || modelNames == null || modelNames.isEmpty()) {
            return;
        }
        Set<String> unavailable = new LinkedHashSet<String>();
        for (String modelName : modelNames) {
            String normalized = normalize(modelName);
            if (normalized != null && !billableModels.contains(normalized)) {
                unavailable.add(normalized);
            }
        }
        if (!unavailable.isEmpty()) {
            log.warn("Configured models are not enabled for SaaS billing and will be rejected for SaaS keys: {}", unavailable);
        }
    }

    static void replaceSnapshotForTest(Collection<String> modelNames) {
        Set<String> replacement = new LinkedHashSet<String>();
        if (modelNames != null) {
            for (String modelName : modelNames) {
                String normalized = normalize(modelName);
                if (normalized != null) {
                    replacement.add(normalized);
                }
            }
        }
        billableModels = Collections.unmodifiableSet(replacement);
        snapshotAvailable = true;
    }

    static void clearSnapshotForTest() {
        billableModels = Collections.emptySet();
        snapshotAvailable = false;
    }

    private static String normalize(String modelName) {
        String normalized = ModelNameUtil.resolveBillingModelName(modelName, null);
        if (normalized == null || normalized.trim().isEmpty()) {
            return null;
        }
        normalized = normalized.trim();
        int providerSeparator = normalized.indexOf('/');
        if (providerSeparator >= 0 && providerSeparator < normalized.length() - 1) {
            normalized = normalized.substring(providerSeparator + 1).trim();
        }
        return normalized.isEmpty() ? null : normalized;
    }

    private static final class BillableModelInfo {
        private String modelName;
    }
}
