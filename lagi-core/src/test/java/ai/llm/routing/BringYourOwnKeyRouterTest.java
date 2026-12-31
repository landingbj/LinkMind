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
import ai.common.ModelService;
import ai.common.pojo.Backend;
import ai.config.pojo.ModelFunctions;
import ai.manager.LlmManager;
import ai.manager.MultimodalAIManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BringYourOwnKeyRouterTest {

    @Test
    void multimodalRegistrationKeepsDirectAndNexrouterAdaptersForSameNativeModel() throws Exception {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        try {
            Backend direct = Backend.builder()
                    .name("chatgpt")
                    .type("OpenAI")
                    .enable(true)
                    .model("gpt-5.4")
                    .driver(OpenAIStandardAdapter.class.getName())
                    .apiKey("direct-openai-key")
                    .apiAddress("http://localhost:18090/openai/v1/responses")
                    .build();
            Backend nexrouter = Backend.builder()
                    .name("chatgpt-nexrouter")
                    .type("OpenAI")
                    .enable(true)
                    .model("gpt-5.4")
                    .driver(OpenAIStandardAdapter.class.getName())
                    .apiKey("nexrouter-key")
                    .apiAddress("https://api.nexrouter.ai/v1/chat/completions")
                    .build();
            String functionsJson = "{\"chat\":{\"backends\":["
                    + "{\"backend\":\"chatgpt\",\"enable\":true,\"stream\":true,\"protocol\":\"response\",\"priority\":120},"
                    + "{\"backend\":\"chatgpt-nexrouter\",\"enable\":true,\"stream\":true,\"protocol\":\"response\",\"priority\":120}"
                    + "]}}";
            ModelFunctions functions = new ObjectMapper().readValue(functionsJson, ModelFunctions.class);

            MultimodalAIManager.register(Arrays.asList(direct, nexrouter), functions);

            ModelService registeredDirect = (ModelService) manager.getAdapter("gpt-5.4");
            ModelService registeredNexrouter = (ModelService) manager.getAdapter("chatgpt-nexrouter/gpt-5.4");
            assertNotNull(registeredDirect);
            assertNotNull(registeredNexrouter);
            assertEquals("OpenAI", registeredDirect.getType());
            assertEquals("OpenAI", registeredNexrouter.getType());
            assertEquals("OpenAI", ((ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("openai/gpt-5.4")).getType());
            assertTrue(BringYourOwnKeyRouter.configuredCloudModels(null).contains("OpenAI/gpt-5.4"));
            assertTrue(BringYourOwnKeyRouter.configuredCloudModels(null).contains("gpt-5.4"));
            assertEquals("OpenAI/gpt-5.4", BringYourOwnKeyRouter.resolveCloudModelAlias("gpt-5.4"));
            assertEquals("OpenAI/gpt-5.4", BringYourOwnKeyRouter.resolveCloudModelAlias("openai/gpt-5.4"));
            assertEquals("chatgpt-nexrouter/gpt-5.4",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("openai/gpt-5.4"));
            assertEquals("chatgpt-nexrouter/gpt-5.4",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("gpt-5.4"));
        } finally {
            manager.clear();
        }
    }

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
    void openAiCloudAliasUsesNexrouterWithoutChangingDirectByokRoute() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        GPTAdapter directOpenAi = new GPTAdapter();
        directOpenAi.setType("OpenAI");
        directOpenAi.setModel("gpt-5.4");
        directOpenAi.setApiAddress("http://localhost:18090/openai/v1/responses");
        OpenAIStandardAdapter nexrouterOpenAi = new OpenAIStandardAdapter();
        nexrouterOpenAi.setType("OpenAI");
        nexrouterOpenAi.setBackend("chatgpt-nexrouter");
        nexrouterOpenAi.setModel("gpt-5.4");
        nexrouterOpenAi.setApiAddress("https://api.nexrouter.ai/v1/chat/completions");
        nexrouterOpenAi.setApiKey("nexrouter-key");
        manager.register("gpt-5.4-direct", directOpenAi);
        manager.register("chatgpt-nexrouter/gpt-5.4", nexrouterOpenAi);

        try {
            ModelService cloudRoute = (ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("openai/gpt-5.4");
            assertEquals("OpenAI", cloudRoute.getType());
            assertEquals("https://api.nexrouter.ai/v1/chat/completions", cloudRoute.getApiAddress());
            assertNull(BringYourOwnKeyRouter.upstreamForCloudAlias("openai/gpt-not-configured"));
            assertEquals("OpenAI", ((ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("gpt-5.4")).getType());

            BringYourOwnKeyRouter.Decision byok = BringYourOwnKeyRouter.resolve("gpt-5.4", "sk-caller-openai");
            assertTrue(byok.isDirect());
            assertEquals("gpt-5.4", byok.getResolvedModel());
            assertEquals("OpenAI/gpt-5.4", byok.getPublicModel());
            assertTrue(BringYourOwnKeyRouter.configuredDirectModels().contains("OpenAI/gpt-5.4"));
            assertFalse(BringYourOwnKeyRouter.configuredDirectModels().contains("NexrouterOpenAI/gpt-5.4"));
        } finally {
            manager.clear();
        }
    }

    @Test
    void nexrouterCloudAliasUsesActualProviderQualifiedManagerRegistration() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        OpenAIStandardAdapter nexrouter = new OpenAIStandardAdapter();
        nexrouter.setType("OpenAI");
        nexrouter.setBackend("chatgpt-nexrouter");
        nexrouter.setModel("gpt-5.4");
        nexrouter.setApiKey("nexrouter-key");
        manager.register("chatgpt-nexrouter/gpt-5.4", nexrouter);

        try {
            assertEquals("OpenAI/gpt-5.4", BringYourOwnKeyRouter.resolveCloudModelAlias("gpt-5.4"));
            assertEquals("chatgpt-nexrouter/gpt-5.4",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("gpt-5.4"));
            assertEquals("OpenAI", ((ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("gpt-5.4")).getType());
        } finally {
            manager.clear();
        }
    }

    @Test
    void cloudAliasesIncludeEveryModelFamilyUsingNexrouter() {
        LlmManager manager = LlmManager.getInstance();
        manager.clear();
        OpenAIStandardAdapter gpt = new OpenAIStandardAdapter();
        gpt.setType("OpenAI");
        gpt.setBackend("chatgpt-nexrouter");
        gpt.setModel("gpt-5.4");
        gpt.setApiAddress("https://api.nexrouter.ai/v1/chat/completions");
        gpt.setApiKey("nexrouter-key");
        OpenAIStandardAdapter gemini = new OpenAIStandardAdapter();
        gemini.setType("Google");
        gemini.setBackend("gemini");
        gemini.setModel("gemini-4-neon");
        gemini.setApiAddress("https://api.nexrouter.ai/v1/chat/completions");
        gemini.setApiKey("nexrouter-key");
        OpenAIStandardAdapter claude = new OpenAIStandardAdapter();
        claude.setType("Anthropic");
        claude.setBackend("claude");
        claude.setModel("claude-sonnet-4-8");
        claude.setApiAddress("https://api.nexrouter.ai/v1/chat/completions");
        claude.setApiKey("nexrouter-key");
        manager.register("chatgpt-nexrouter/gpt-5.4", gpt);
        manager.register("gemini-4-neon", gemini);
        manager.register("claude-sonnet-4-8", claude);

        try {
            assertTrue(BringYourOwnKeyRouter.configuredCloudModels(null).contains("OpenAI/gpt-5.4"));
            assertTrue(BringYourOwnKeyRouter.configuredCloudModels(null).contains("Google/gemini-4-neon"));
            assertTrue(BringYourOwnKeyRouter.configuredCloudModels(null).contains("Anthropic/claude-sonnet-4-8"));
            assertEquals("OpenAI/gpt-5.4", BringYourOwnKeyRouter.resolveCloudModelAlias("gpt-5.4"));
            assertEquals("Google/gemini-4-neon",
                    BringYourOwnKeyRouter.resolveCloudModelAlias("google/gemini-4-neon"));
            assertEquals("Anthropic/claude-sonnet-4-8",
                    BringYourOwnKeyRouter.resolveCloudModelAlias("anthropic/claude-sonnet-4-8"));
            assertEquals("chatgpt-nexrouter/gpt-5.4",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("openai/gpt-5.4"));
            assertEquals("gemini-4-neon",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("google/gemini-4-neon"));
            assertEquals("claude-sonnet-4-8",
                    BringYourOwnKeyRouter.resolveNexrouterRegistrationId("anthropic/claude-sonnet-4-8"));
            assertEquals("Google", ((ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("google/gemini-4-neon")).getType());
            assertEquals("Anthropic", ((ModelService)
                    BringYourOwnKeyRouter.upstreamForCloudAlias("anthropic/claude-sonnet-4-8")).getType());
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
