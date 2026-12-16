package ai.llm.service;

import ai.openai.pojo.ChatCompletionRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillingModelRegistryTest {

    @AfterEach
    void clearSnapshot() {
        BillingModelRegistry.clearSnapshotForTest();
    }

    @Test
    void preservesDistinctDatabaseIdentitiesForQualifiedAndBareNames() {
        BillingModelRegistry.replaceSnapshotForTest(
                BillingModelRegistry.BillingModel.of(309, "openai", "gpt-6.2-sol"),
                BillingModelRegistry.BillingModel.of(318, "openai", "openai/gpt-6.2-sol"),
                BillingModelRegistry.BillingModel.of(191, "zai", "glm-4.7-flash"));

        assertEquals(309, BillingModelRegistry.resolve("gpt-6.2-sol").getModelId());
        assertEquals(318, BillingModelRegistry.resolve("openai/gpt-6.2-sol").getModelId());
        assertTrue(BillingModelRegistry.isBillable("zai/glm-4.7-flash"));
        assertFalse(BillingModelRegistry.isBillable("missing-model"));
        assertEquals(191, BillingModelRegistry.resolve("zai/glm-4.7-flash").getModelId());
        assertEquals("glm-4.7-flash", BillingModelRegistry.resolveById(191).getModelName());
        assertNull(BillingModelRegistry.resolveById(999));
    }

    @Test
    void preservesResolvedBillingIdentityWhenRoutingCopiesTheRequest() {
        ChatCompletionRequest original = new ChatCompletionRequest();
        original.setModel("gpt-6.2-sol");
        original.setBillingModelId(309);
        original.setBillingModelName("gpt-6.2-sol");

        ChatCompletionRequest copy = new ChatCompletionRequest();
        original.copyAccountAttributionTo(copy);
        copy.setModel("openai/gpt-6.2-sol");

        assertEquals(309, copy.getBillingModelId());
        assertEquals("gpt-6.2-sol", copy.getBillingModelName());
        assertEquals("openai/gpt-6.2-sol", copy.getModel());
    }
}
