package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LoyaltyServiceTest {

    @Test
    void stampMessageNamesTheCardAndTheRewardWhenFull() {
        assertEquals("Kopi Card: 3 of 10.", LoyaltyService.stampMessage("Kopi Card", 3, 10, "a free drink"));
        assertEquals("Kopi Card is full (10/10). a free drink is ready.",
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
}
