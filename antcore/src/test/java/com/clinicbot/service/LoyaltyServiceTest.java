package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoyaltyServiceTest {

    @Test
    void stampMessageNamesTheCardAndTheRewardWhenFull() {
        assertEquals("Kopi Card\n●●●○○○○○○○\n3 of 10.", LoyaltyService.stampMessage("Kopi Card", 3, 10, "a free drink"));
        assertEquals("Kopi Card\n●●●●●●●●●●\n10 of 10. a free drink is ready. Say claim or redeem when you want it.",
                LoyaltyService.stampMessage("Kopi Card", 10, 10, "a free drink"));
    }

    @Test
    void fullCardRefusesAnotherStamp() {
        assertThrows(IllegalArgumentException.class, () -> LoyaltyService.addStamp(10, 10));
        assertEquals(4, LoyaltyService.addStamp(3, 10));
    }

    @Test
    void missingProgramUsesTheClinicDefaults() {
        assertEquals("Stamp card", LoyaltyService.cardName(new Tenant()));
        assertEquals(10, LoyaltyService.goal(null));
        assertEquals("a reward from the clinic", LoyaltyService.reward(new Tenant()));
    }

    @Test
    void customerAsksToRedeemInAnyOfTheChatLanguages() {
        assertTrue(LoyaltyService.wantsRedeem("I wan to redeem"));
        assertTrue(LoyaltyService.wantsRedeem("I would like to claim the skin booster stamp card"));
        assertTrue(LoyaltyService.wantsRedeem("wan to claim skin booster stamp"));
        assertTrue(LoyaltyService.wantsRedeem("nak tebus"));
        assertTrue(LoyaltyService.wantsRedeem("我要兑换"));
        assertFalse(LoyaltyService.wantsRedeem("hi"));
        assertFalse(LoyaltyService.wantsRedeem("please read the disclaimer"));
        assertFalse(LoyaltyService.wantsRedeem("is my card claimed"));
        assertEquals("●●○○", LoyaltyService.chops(2, 4));
    }

    @Test
    void namedCardPrefersTheEventWrittenInTheMessage() {
        java.util.Map<String, Object> skin = new java.util.LinkedHashMap<String, Object>();
        skin.put("id", "c1");
        skin.put("event", "Skin Booster B2F1");
        skin.put("name", "Skin Booster B2F1");
        java.util.Map<String, Object> other = new java.util.LinkedHashMap<String, Object>();
        other.put("id", "c2");
        other.put("event", "Kopi Card");
        other.put("name", "Kopi Card");
        java.util.List<java.util.Map<String, Object>> cards = new java.util.ArrayList<java.util.Map<String, Object>>();
        cards.add(other);
        cards.add(skin);
        assertEquals("c1", LoyaltyService.namedCard(cards, "I would like to claim the skin booster stamp card").get("id"));
        assertEquals(null, LoyaltyService.namedCard(cards, "I want to claim"));
    }
}
