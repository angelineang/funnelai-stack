package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandoverIdleTest {

    @Test
    void usesCompanyTimeoutMinutesNotAHardcodedFive() {
        Instant handoverAt = Instant.parse("2026-12-12T00:00:00Z");
        Instant now = handoverAt.plus(8, ChronoUnit.MINUTES);

        assertFalse(ConversationService.handoverIdleExpired(handoverAt, handoverAt, now, 10));
        assertTrue(ConversationService.handoverIdleExpired(handoverAt, handoverAt, now, 8));
        assertTrue(ConversationService.handoverIdleExpired(handoverAt, handoverAt, now, 5));
    }

    @Test
    void lastCustomerMessageAnchorsTheIdleClock() {
        Instant handoverAt = Instant.parse("2026-12-12T00:00:00Z");
        Instant lastCustomer = Instant.parse("2026-12-12T00:04:00Z");
        Instant now = Instant.parse("2026-12-12T00:08:00Z");

        assertFalse(ConversationService.handoverIdleExpired(lastCustomer, handoverAt, now, 5));
        assertTrue(ConversationService.handoverIdleExpired(lastCustomer, handoverAt, now, 4));
    }

    @Test
    void staffSilenceDoesNotMatterWithoutCustomerAnchorFallsBackToHandoverAt() {
        Instant handoverAt = Instant.parse("2026-12-12T00:00:00Z");
        Instant now = handoverAt.plus(5, ChronoUnit.MINUTES);

        assertTrue(ConversationService.handoverIdleExpired(null, handoverAt, now, 5));
        assertFalse(ConversationService.handoverIdleExpired(null, handoverAt, now.minusSeconds(1), 5));
    }
}
