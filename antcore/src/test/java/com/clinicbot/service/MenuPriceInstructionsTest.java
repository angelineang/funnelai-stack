package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Menu / First Trial prices in knowledge must stay findable for price questions. */
class MenuPriceInstructionsTest {

    @Test
    void priceAskDetection() {
        assertTrue(RagService.looksLikePriceAsk("How much the price for all?"));
        assertTrue(RagService.looksLikePriceAsk("berapa harga rejuran"));
        assertFalse(RagService.looksLikePriceAsk("What time do you open?"));
    }

    @Test
    void chunksMentionPublishedFee() {
        assertFalse(RagService.chunksMentionPrice(Collections.singletonList("Rejuran Healer improves skin")));
        assertTrue(RagService.chunksMentionPrice(Collections.singletonList("Price\nFirst Trial from RM299")));
    }
}
