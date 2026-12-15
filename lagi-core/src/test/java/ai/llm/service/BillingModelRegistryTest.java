package ai.llm.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillingModelRegistryTest {

    @AfterEach
    void clearSnapshot() {
        BillingModelRegistry.clearSnapshotForTest();
    }

    @Test
    void resolvesProviderQualifiedConfiguredModelsFromTheRegistrationSnapshot() {
        BillingModelRegistry.replaceSnapshotForTest(Arrays.asList("qwen4-max", "glm-4.7-flash"));

        assertTrue(BillingModelRegistry.isBillable("Alibaba/qwen4-max"));
        assertTrue(BillingModelRegistry.isBillable("zai/glm-4.7-flash"));
        assertFalse(BillingModelRegistry.isBillable("missing-model"));
        assertEquals("glm-4.7-flash", BillingModelRegistry.resolveBillableModelName("zai/glm-4.7-flash"));
    }
}
