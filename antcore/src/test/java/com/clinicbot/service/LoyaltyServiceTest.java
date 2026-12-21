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
        assertEquals("Kopi Card\n●●●●●●●●●●\n10 of 10. a free drink is ready. Say redeem when you want it.",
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
        assertEquals("a reward", LoyaltyService.reward(new Tenant()));
    }

    @Test
    void customerAsksToRedeemInAnyOfTheChatLanguages() {
        assertTrue(LoyaltyService.wantsRedeem("I wan to redeem"));
        assertTrue(LoyaltyService.wantsRedeem("nak tebus"));
        assertTrue(LoyaltyService.wantsRedeem("我要兑换"));
        assertTrue(LoyaltyService.wantsRedeem("I want to claim my stamp card"));
        assertTrue(LoyaltyService.wantsRedeem("nak tuntut kad setem"));
        assertTrue(LoyaltyService.wantsRedeem("我要领取印章卡奖励"));
        assertTrue(LoyaltyService.wantsRedeem("can I use my stamp card?"));
        assertFalse(LoyaltyService.wantsRedeem("hi"));
        assertFalse(LoyaltyService.wantsRedeem("how much is the treatment?"));
        assertEquals("●●○○", LoyaltyService.chops(2, 4));
    }
}
