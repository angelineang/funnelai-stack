package com.clinicbot.service;

import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertFalse(RagServiceImpl.chunksMentionPrice(Collections.singletonList(
                "Do not state a price. Ask the guest to WhatsApp for the current fee.")));
        assertTrue(RagServiceImpl.chunksMentionPrice(Collections.singletonList("Price\nFirst Trial from RM299")));
    }

    @Test
    void vagueHowMuchSearchesTheDiscussedTreatment() {
        String extra = "Discussed treatment: juvelook and rejuran\n";
        assertEquals("juvelook and rejuran price",
                RagServiceImpl.priceSearchQuestion("How much is it?", extra));
        assertEquals("How much is Rejuran?",
                RagServiceImpl.priceSearchQuestion("How much is Rejuran?", extra));
    }
}
