package com.clinicbot.service;

import com.clinicbot.domain.SubscriptionStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ModelRouteTest {

    @Test
    public void platformRouteSendsPhotosToGeminiAndShortQuestionsToChatGpt() {
        assertEquals("gemini", ModelRoute.choose("[image] a rash photo", null));
        assertEquals("openai", ModelRoute.choose("How much is the facial?", Collections.<String>emptyList()));
        assertEquals("claude", ModelRoute.choose("Which peel is safe after retinol?", null));
    }

    @Test
    public void companyKeysLimitTheRouteToThoseModels() {
        assertEquals("claude", ModelRoute.choose("How much is the facial?", Arrays.asList("claude")));
        assertEquals("grok", ModelRoute.choose("[image]", Arrays.asList("grok", "deepseek")));
        assertEquals("deepseek", ModelRoute.choose("Which peel is safe after retinol?", Arrays.asList("deepseek", "llama")));
    }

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
