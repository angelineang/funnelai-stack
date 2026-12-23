package com.clinicbot.service;

import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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

    @Test
    void stampPromoSyncsNameGoalRewardIntoProgram() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(org.mockito.ArgumentMatchers.any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        LoyaltyService service = new LoyaltyService(mock(LeadRepository.class),
                mock(LoyaltyStampRepository.class), mock(LoyaltyCardRepository.class),
                mock(TenantRepository.class), mock(PromotionRepository.class),
                mock(ConversationService.class), txManager);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        tenant.setLoyaltyGoal(Integer.valueOf(2));
        Promotion promo = new Promotion();
        promo.setId(7L);
        promo.setTenantId(1L);
        promo.setTitle("Skin Booster B3F1");
        promo.setCategory("stamp");
        promo.setStampGoal(Integer.valueOf(3));
        promo.setStampReward("1 free Skin Booster session");
        service.syncPromotionProgram(tenant, promo);
        java.util.List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.saved(tenant.getLoyaltyPrograms());
        assertEquals(1, programs.size());
        assertEquals("7", programs.get(0).promotionId);
        assertEquals("Skin Booster B3F1", programs.get(0).name);
        assertEquals(3, programs.get(0).goal);
        assertEquals("1 free Skin Booster session", programs.get(0).reward);
        assertEquals(Integer.valueOf(3), tenant.getLoyaltyGoal());
        // Goal edit in Promo renames + re-goals the same program, no duplicate.
        promo.setTitle("Skin Booster B2F1");
        promo.setStampGoal(Integer.valueOf(2));
        service.syncPromotionProgram(tenant, promo);
        programs = LoyaltyPrograms.saved(tenant.getLoyaltyPrograms());
        assertEquals(1, programs.size());
        assertEquals(2, programs.get(0).goal);
        assertEquals("Skin Booster B2F1", programs.get(0).name);
    }
}
