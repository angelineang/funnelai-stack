package com.clinicbot.service;

import com.clinicbot.domain.SubscriptionStatus;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

public class ModelRouteTest {

    private static String decide(String q) { return ModelRuleEngine.DEFAULT.decide(q, null); }
    private static String decide(String q, String... e) { return ModelRuleEngine.DEFAULT.decide(q, Arrays.asList(e)); }

    @Test public void photoGoesToGeminiOnPlatformRoute() {
        assertEquals("gemini", decide("[image] rash photo"));
        assertEquals("gemini", decide("[image]"));
        assertEquals("gemini", decide("[photo] face"));
    }

    @Test public void photoWithGrokByokUsesGrok() {
        assertEquals("grok", decide("[image] bruise", "grok", "deepseek"));
    }

    @Test public void photoWithClaudeOnlyFallsToClaudeVision() {
        assertEquals("claude", decide("[image]", "claude", "llama"));
    }

    @Test public void chineseMessageGoesToChatGptOnPlatformRoute() {
        assertEquals("openai", decide("\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8"));
    }

    @Test public void chineseMessageGoesToQwenWhenByokSaved() {
        assertEquals("qwen", decide("\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8", "qwen", "openai"));
    }

    @Test public void technicalGoesToClaudeOnPlatformRoute() {
        assertEquals("claude", decide("Which peel is safe after retinol?"));
        assertEquals("claude", decide("What is the contraindication for laser treatment?"));
    }

    @Test public void longQuestionIsStillTechnical() {
        assertEquals("claude", decide("Can you tell me more about all the services and packages that you currently offer?"));
    }

    @Test public void technicalWithDeepSeekByokPrefersDeepSeek() {
        assertEquals("deepseek", decide("Which peel is safe after retinol?", "deepseek", "llama"));
    }

    @Test public void technicalWithClaudeAndDeepSeekPrefersClaude() {
        assertEquals("claude", decide("Compare retinol versus AHA for sensitive skin treatment", "claude", "deepseek"));
    }

    @Test public void generalGoesToChatGptOnPlatformRoute() {
        assertEquals("openai", decide("How much is the facial?"));
        assertEquals("openai", decide("What time do you open?"));
        assertEquals("openai", decide("Hi"));
    }

    @Test public void generalWithLlamaByokUsesLlama() {
        assertEquals("llama", decide("What time do you open?", "llama", "deepseek"));
    }

    @Test public void generalWithGrokByokUsesGrokBeforeLlama() {
        assertEquals("grok", decide("Do you have promotions today?", "grok", "llama"));
    }

    @Test public void photoStillBeatsIndustryUntilTheOrderChanges() {
        ModelRuleEngine engine = new ModelRuleEngine(ModelRuleEngine.DEFAULT_RULES);
        assertEquals("gemini", engine.decide("[image] rash", null, "healthcare"));
        assertEquals("openai", engine.decide("\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8", null, "healthcare"));
        assertEquals(Arrays.asList("PHOTO", "CHINESE", "INDUSTRY", "TECHNICAL", "GENERAL"),
                engine.getStageOrder());
    }

    @Test public void industryFirstAnswersAPhotoWithTheIndustryModel() {
        ModelRuleEngine engine = new ModelRuleEngine(ModelRuleEngine.DEFAULT_RULES, null,
                Arrays.asList("INDUSTRY", "PHOTO", "CHINESE"));
        assertEquals("claude", engine.decide("[image] rash", null, "healthcare"));
        assertEquals("gemini", engine.decide("[image] rash", null, null));
    }

    @Test public void chineseDropsBelowIndustryWhilePhotosStayFirst() {
        ModelRuleEngine engine = new ModelRuleEngine(ModelRuleEngine.DEFAULT_RULES, null,
                Arrays.asList("PHOTO", "INDUSTRY", "CHINESE"));
        assertEquals("gemini", engine.decide("[photo] face", null, "healthcare"));
        assertEquals("claude", engine.decide("\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8", null, "healthcare"));
        assertEquals("openai", engine.decide("\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8", null, ""));
    }

    @Test public void grokDeepSeekQwenLlamaNotOnPlatformRoute() {
        for (String q : new String[]{"[image]", "What time?", "Which peel?"}) {
            String r = decide(q);
            assertTrue(r.equals("gemini") || r.equals("openai") || r.equals("claude"),
                "Platform route for '" + q + "' gave '" + r + "' ? must be gemini/openai/claude");
        }
    }

    @Test public void subscriptionClockStartsMonthAndExpires() {
        Instant now = Instant.parse("2026-12-04T00:00:00Z");
        assertEquals(SubscriptionClock.Action.START,  SubscriptionClock.decide(SubscriptionStatus.ACTIVE, null, now));
        assertEquals(SubscriptionClock.Action.NONE,   SubscriptionClock.decide(SubscriptionStatus.ACTIVE, now.plusSeconds(60), now));
        assertEquals(SubscriptionClock.Action.EXPIRE, SubscriptionClock.decide(SubscriptionStatus.ACTIVE, now.minusSeconds(60), now));
        assertEquals(SubscriptionClock.Action.NONE,   SubscriptionClock.decide(SubscriptionStatus.EXPIRED, now.minusSeconds(60), now));
    }
}
