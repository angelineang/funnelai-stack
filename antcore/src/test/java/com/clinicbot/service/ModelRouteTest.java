package com.clinicbot.service;

import com.clinicbot.domain.SubscriptionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for the model routing rule engine and the subscription clock.
 * Rules are: IMAGE first, then TECHNICAL, then GENERAL (catch-all).
 */
public class ModelRouteTest {

    private static String decide(String question) {
        return ModelRuleEngine.DEFAULT.decide(question, null);
    }

    private static String decide(String question, String... enabled) {
        return ModelRuleEngine.DEFAULT.decide(question, Arrays.asList(enabled));
    }

    // ---- Platform route (no company keys) -----------------------------------

    @Test
    public void imageGoesToGeminiOnThePlatformRoute() {
        assertEquals("gemini", decide("[image] a rash photo"));
        assertEquals("gemini", decide("[image]"));
        assertEquals("gemini", decide("[photo] face shot"));
    }

    @Test
    public void technicalQuestionGoesToClaudeOnThePlatformRoute() {
        assertEquals("claude", decide("Which peel is safe after retinol?"));
        assertEquals("claude", decide("What is the contraindication for this treatment?"));
        assertEquals("claude", decide("How does the laser procedure work and what is the aftercare protocol?"));
    }

    @Test
    public void shortGeneralQuestionGoesToOpenAiOnThePlatformRoute() {
        assertEquals("openai", decide("How much is the facial?"));
        assertEquals("openai", decide("What time do you open?"));
        assertEquals("openai", decide("Hi"));
    }

    @Test
    public void longQuestionWithoutTechnicalTermsIsStillTechnical() {
        // 14 words — passes the word-count threshold (> 12)
        assertEquals("claude", decide("Can you tell me more about all the services and packages that you currently offer?"));
    }

    // ---- BYOK route (company has own keys) ----------------------------------

    @Test
    public void companyKeysLimitTheRouteToThoseModels() {
        // only claude → all types go to claude
        assertEquals("claude", decide("How much is the facial?", "claude"));
        // only deepseek and llama → technical picks deepseek (first in TECHNICAL preference)
        assertEquals("deepseek", decide("Which peel is safe after retinol?", "deepseek", "llama"));
        // only grok and deepseek → image picks grok (grok before deepseek in IMAGE preference)
        assertEquals("grok", decide("[image]", "grok", "deepseek"));
    }

    @Test
    public void byokFallsBackToFirstAvailableWhenNoneMatchThePreference() {
        // llama is last in every preference list; image with only llama falls back to llama
        assertEquals("llama", decide("[image]", "llama"));
        // qwen only → general goes to qwen
        assertEquals("qwen", decide("What are your hours?", "qwen"));
    }

    // ---- Custom rule engine -------------------------------------------------

    @Test
    public void customRuleEngineCanOverrideDefaultBehaviour() {
        // A clinic might add a "promotion" rule before the general rule
        ModelRuleEngine custom = new ModelRuleEngine(java.util.Arrays.asList(
            new RoutingRule("PROMO", "Promotional questions",
                fact -> fact.contains("promotion") || fact.contains("discount"),
                "openai", "grok"),
            new RoutingRule("IMAGE", "Photo messages",
                fact -> fact.startsWith("[image]") || fact.startsWith("[photo]"),
                "gemini", "openai"),
            new RoutingRule("GENERAL", "Catch-all",
                fact -> true,
                "claude", "openai")
        ));
        // "promotion" matches PROMO → openai
        assertEquals("openai", custom.decide("Do you have any promotion today?", null));
        // "[image]" does not match PROMO, matches IMAGE → gemini
        assertEquals("gemini", custom.decide("[image] selfie", null));
        // normal question hits GENERAL → claude (first in platform pool)
        assertEquals("claude", custom.decide("What time do you open?", null));
    }

    // ---- Subscription clock -------------------------------------------------

    @Test
    public void aMissingEndStartsTheMonthAndAPastEndExpires() {
        Instant now = Instant.parse("2026-12-04T00:00:00Z");
        assertEquals(SubscriptionClock.Action.START,
                SubscriptionClock.decide(SubscriptionStatus.ACTIVE, null, now));
        assertEquals(SubscriptionClock.Action.NONE,
                SubscriptionClock.decide(SubscriptionStatus.ACTIVE, now.plusSeconds(60), now));
        assertEquals(SubscriptionClock.Action.EXPIRE,
                SubscriptionClock.decide(SubscriptionStatus.ACTIVE, now.minusSeconds(60), now));
        assertEquals(SubscriptionClock.Action.NONE,
                SubscriptionClock.decide(SubscriptionStatus.EXPIRED, now.minusSeconds(60), now));
    }
}
