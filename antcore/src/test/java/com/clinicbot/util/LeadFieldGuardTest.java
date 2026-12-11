package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadFieldGuardTest {

    @Test
    void rejectsInterestLinesForNamePhoneOccupation() {
        assertFalse(LeadFieldGuard.validPersonName("I m interested in rejuran"));
        assertFalse(LeadFieldGuard.validContactPhone("I m interested in rejuran"));
        assertFalse(LeadFieldGuard.validOccupation("I m interested in rejuran"));
        assertFalse(LeadFieldGuard.validMainConcern("Hi"));
        assertTrue(LeadFieldGuard.validPersonName("Aina Tan"));
        assertTrue(LeadFieldGuard.validContactPhone("601137249123"));
        assertTrue(LeadFieldGuard.validOccupation("Nurse"));
    }
}
