package com.clinicbot.service;

import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfferDetailAskTest {

    private static final String EXTRA =
            "Discussed treatment: General\n"
                    + "Verified promotions active today (confirm only these):\n"
                    + "- Skin Booster B2F1: Buy 2 free 1\n";

    @Test
    void detectsOfferAndIncludedDetailAsks() {
        assertTrue(OfferDetailAsk.isDetailAsk("Yes please, what is this offer about?"));
        assertTrue(OfferDetailAsk.isDetailAsk(
                "What is treatment about? Wat kind of service and product include in the treatment?"));
        assertTrue(OfferDetailAsk.isDetailAsk("Tawaran ini tentang apa? Produk apa yang termasuk?"));
        assertTrue(OfferDetailAsk.isDetailAsk("这个优惠包括什么产品？"));
        assertFalse(OfferDetailAsk.isDetailAsk("What time do you open?"));
        assertFalse(OfferDetailAsk.isDetailAsk("How much is Rejuran?"));
        assertFalse(OfferDetailAsk.isDetailAsk("What is Rejuran HB?"));
    }

    @Test
    void topicComesFromVerifiedPromoNotGenericInterest() {
        assertEquals("Skin Booster B2F1", OfferDetailAsk.topicFrom(EXTRA));
        assertEquals("", OfferDetailAsk.topicFrom("Discussed treatment: General\n"));
        assertEquals("Hydrafacial",
                OfferDetailAsk.topicFrom("Discussed treatment: Hydrafacial\n"));
        assertEquals("", OfferDetailAsk.topicFrom(null));
    }

    @Test
    void searchQuestionLeadsWithTopicSoProductChunksRank() {
        String search = OfferDetailAsk.searchQuestion("what is this offer about?", EXTRA);
        assertTrue(search.startsWith("Skin Booster B2F1 product service included details"), search);
        // No known topic: search the customer's words unchanged, invent nothing.
        assertEquals("what is this offer about?",
                OfferDetailAsk.searchQuestion("what is this offer about?", ""));
        // Not a detail ask: unchanged.
        assertEquals("opening hours", OfferDetailAsk.searchQuestion("opening hours", EXTRA));
    }

    @Test
    void detailAsksNeverUseGeneralKnowledgeOrPlannerSkips() {
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer("what is this offer about?"));
        assertFalse(RagServiceImpl.allowsGeneralKnowledgeAnswer(
                "What kind of service and product include in the treatment?"));
        assertTrue(RagServiceImpl.allowsGeneralKnowledgeAnswer("What is Rejuran HB?"));
        assertTrue(FollowUpSearch.needsPlanner("what is this offer about?"));
    }

    @Test
    void promptRuleNamesSpecificProductsAndForbidsInventedOnes() {
        String rule = OfferDetailAsk.promptRule();
        assertTrue(rule.contains("name the exact product"));
        assertTrue(rule.contains("do not invent product names"));
        assertTrue(rule.contains("never invent a price"));
    }
}
