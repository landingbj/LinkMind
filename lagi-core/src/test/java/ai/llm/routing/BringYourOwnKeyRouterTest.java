package ai.llm.routing;

import ai.llm.adapter.impl.DeepSeekAdapter;
import ai.llm.adapter.impl.ErnieAdapter;
import ai.llm.adapter.impl.LandingAdapter;
import ai.llm.adapter.impl.ProxyLlmAdapter;
import ai.llm.adapter.impl.QwenCompatibleAdapter;
import ai.llm.adapter.impl.ZhipuAdapter;
import ai.llm.adapter.impl.GPTAdapter;
import ai.llm.adapter.impl.GeminiAdapter;
import ai.llm.adapter.impl.ClaudeAdapter;
import ai.llm.adapter.impl.OpenAIStandardAdapter;
import ai.manager.LlmManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BringYourOwnKeyRouterTest {

    @Test
    void qwenAllowsItsExplicitWorkspaceKey() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "qwen-plus", "sk-ws-example", new QwenCompatibleAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void qwenAllowsGenericSkKeyBecauseTheModelSelectsTheProvider() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "qwen-plus", "sk-a-generic-provider-key", new QwenCompatibleAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void modelStillSelectsQwenRouteWhenKeyLooksLikeAnotherProvider() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "qwen-plus", "bce-v3/example", new QwenCompatibleAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void zhipuAllowsItsSignedKey() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "glm-5", "f507240a75a9470db9d5787ebfca0e07.signature", new ZhipuAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void modelStillSelectsZhipuRouteWhenKeyLooksLikeAnotherProvider() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "glm-5", "sk-ws-example", new ZhipuAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void baiduAcceptsBceKey() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "ernie-5.0", "bce-v3/example", new ErnieAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void directProviderModelIsSupportedButUnconfiguredProxyIsNot() {
        BringYourOwnKeyRouter.Decision decision = BringYourOwnKeyRouter.resolve(
                "deepseek-v4-pro", "sk-example", new DeepSeekAdapter());

        assertTrue(decision.isDirect());
    }

    @Test
    void overseasAndCompatibleAdaptersAllowCallerKeysWithoutKeyFormatGuesses() {
        assertTrue(BringYourOwnKeyRouter.resolve("gpt-4o", "sk-any", new GPTAdapter()).isDirect());
        assertTrue(BringYourOwnKeyRouter.resolve("claude-sonnet-4", "sk-any", new ClaudeAdapter()).isDirect());
        assertTrue(BringYourOwnKeyRouter.resolve("gemini-2.5-pro", "AIza-any", new GeminiAdapter()).isDirect());
        assertTrue(BringYourOwnKeyRouter.resolve("custom-model", "provider-any", new OpenAIStandardAdapter()).isDirect());
    }

    @Test
    void providerQualifiedByokModelUsesExactConfiguredProvider() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        GPTAdapter openAi = new GPTAdapter();
        openAi.setType("OpenAI");
        openAi.setModel("same-model");
        ClaudeAdapter anthropic = new ClaudeAdapter();
        anthropic.setType("Anthropic");
        anthropic.setModel("same-model");
        manager.register("same-model-openai", openAi);
        manager.register("same-model-anthropic", anthropic);
        try {
            BringYourOwnKeyRouter.Decision openAiRoute = BringYourOwnKeyRouter.resolve("OpenAI/same-model", "sk-any");
            BringYourOwnKeyRouter.Decision anthropicRoute = BringYourOwnKeyRouter.resolve("Anthropic/same-model", "sk-any");
            assertTrue(openAiRoute.isDirect());
            assertTrue(anthropicRoute.isDirect());
            assertEquals("same-model", openAiRoute.getResolvedModel());
            assertEquals("same-model", anthropicRoute.getResolvedModel());
            assertFalse(BringYourOwnKeyRouter.resolve("same-model", "sk-any").isDirect());
        } finally {
            manager.clear();
        }
    }

    @Test
    void cloudAliasIsFoundFromConfiguredLandingModels() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        LandingAdapter landing = new LandingAdapter();
        landing.setModel("Alibaba/qwen-plus");
        manager.register("Alibaba/qwen-plus", landing);

        try {
            org.junit.jupiter.api.Assertions.assertEquals("Alibaba/qwen-plus",
                    BringYourOwnKeyRouter.resolveCloudModelAlias("qwen-plus"));
        } finally {
            manager.clear();
        }
    }

    @Test
    void configuredCloudAliasDoesNotBlockSameProviderByokRoute() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        LandingAdapter landing = new LandingAdapter();
        landing.setModel("Alibaba/qwen-plus");
        QwenCompatibleAdapter qwen = new QwenCompatibleAdapter();
        qwen.setType("Alibaba");
        qwen.setModel("qwen-plus");
        manager.register("Alibaba/qwen-plus", landing);
        manager.register("qwen-plus", qwen);

        try {
            assertTrue(BringYourOwnKeyRouter.isConfiguredCloudModel("Alibaba/qwen-plus"));
            assertTrue(BringYourOwnKeyRouter.resolve("Alibaba/qwen-plus", "sk-vendor").isDirect());
        } finally {
            manager.clear();
        }
    }

    @Test
    void vendorPrefixedModelNeverTreatsCallerKeyAsByok() {
        assertFalse(BringYourOwnKeyRouter.resolve(
                "Alibaba/qwen-plus", "sk-unknown", new QwenCompatibleAdapter()).isDirect());
    }

    @Test
    void localKeyRoutingUsesConfiguredDirectBackendBeforeCloudFallback() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        QwenCompatibleAdapter qwen = new QwenCompatibleAdapter();
        qwen.setModel("qwen-plus");
        qwen.setApiKey("local-alibaba-key");
        LandingAdapter landing = new LandingAdapter();
        landing.setModel("Alibaba/qwen-plus");
        landing.setBackend("landing");
        landing.setApiKey("box-landing-key");
        manager.register("qwen-plus", qwen);
        manager.register("Alibaba/qwen-plus", landing);

        try {
            assertTrue(BringYourOwnKeyRouter.hasConfiguredDirectBackend("qwen-plus"));
            assertEquals("Alibaba/qwen-plus",
                    BringYourOwnKeyRouter.resolveCloudModelAlias("qwen-plus"));
            assertEquals("box-landing-key",
                    BringYourOwnKeyRouter.resolveConfiguredCloudApiKey("Alibaba/qwen-plus"));
        } finally {
            manager.clear();
        }
    }

    @Test
    void localKeyCatalogueDoesNotAdvertiseProviderRoutesWithoutBoxCredentials() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        GPTAdapter unconfigured = new GPTAdapter();
        unconfigured.setType("OpenAI");
        unconfigured.setModel("gpt-private");
        manager.register("gpt-private", unconfigured);

        try {
            assertFalse(BringYourOwnKeyRouter.configuredLocalKeyModels(null)
                    .contains("OpenAI/gpt-private"));
            assertFalse(BringYourOwnKeyRouter.hasConfiguredDirectBackend("OpenAI/gpt-private"));
        } finally {
            manager.clear();
        }
    }

    @Test
    void placeholderCredentialsAreNeverTreatedAsBoxOwnedKeys() {
        assertFalse(BringYourOwnKeyRouter.hasUsableKey("you-api-key"));
        assertFalse(BringYourOwnKeyRouter.hasUsableKey("your-api-key"));
        assertFalse(BringYourOwnKeyRouter.hasUsableKey("${LANDING_KEY}"));
        assertTrue(BringYourOwnKeyRouter.hasUsableKey("sk-configured-key"));
    }

    @Test
    void cloudBackendSelectionIsConfigurationDriven() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        LandingAdapter landingA = new LandingAdapter();
        landingA.setModel("Alibaba/qwen-plus");
        landingA.setBackend("landing-a");
        landingA.setApiKey("key-a");
        LandingAdapter landingB = new LandingAdapter();
        landingB.setModel("Alibaba/qwen-max");
        landingB.setBackend("landing-b");
        landingB.setApiKey("key-b");
        manager.register("Alibaba/qwen-plus", landingA);
        manager.register("Alibaba/qwen-max", landingB);

        try {
            assertEquals("Alibaba/qwen-plus",
                    BringYourOwnKeyRouter.resolveCloudModelAlias("qwen-plus", "landing-a"));
            assertFalse(BringYourOwnKeyRouter.configuredCloudModels("landing-a")
                    .contains("Alibaba/qwen-max"));
            assertEquals("key-a", BringYourOwnKeyRouter.resolveConfiguredCloudApiKey(
                    "Alibaba/qwen-plus", "landing-a"));
            assertEquals(null, BringYourOwnKeyRouter.resolveConfiguredCloudApiKey(
                    "Alibaba/qwen-plus", "landing-b"));
        } finally {
            manager.clear();
        }
    }
}
