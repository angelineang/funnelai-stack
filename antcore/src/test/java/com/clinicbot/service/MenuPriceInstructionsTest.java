package com.clinicbot.service;

import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Menu / First Trial prices in knowledge must stay findable for price questions. */
class MenuPriceInstructionsTest {

    @Test
    void priceAskDetection() {
        assertTrue(RagServiceImpl.looksLikePriceAsk("How much the price for all?"));
        assertTrue(RagServiceImpl.looksLikePriceAsk("berapa harga rejuran"));
        assertFalse(RagServiceImpl.looksLikePriceAsk("What time do you open?"));
    }

    @Test
    void chunksMentionPublishedFee() {
        assertFalse(RagServiceImpl.chunksMentionPrice(Collections.singletonList("Rejuran Healer improves skin")));
        assertTrue(RagServiceImpl.chunksMentionPrice(Collections.singletonList("Price\nFirst Trial from RM299")));
    }
}
