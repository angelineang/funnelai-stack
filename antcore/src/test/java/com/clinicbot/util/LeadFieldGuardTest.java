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
        assertTrue(LeadFieldGuard.validContactPhone("012-345 6789"));
        assertTrue(LeadFieldGuard.validContactPhone("+60 11-3724 9123"));
        assertFalse(LeadFieldGuard.validContactPhone("abc"));
        assertFalse(LeadFieldGuard.validContactPhone("hi"));
        assertFalse(LeadFieldGuard.validPersonName("0123456789"));
        assertTrue(LeadFieldGuard.validOccupation("Nurse"));
        assertTrue(LeadFieldGuard.validAge("28"));
        assertTrue(LeadFieldGuard.validAge("28 years old"));
        assertFalse(LeadFieldGuard.validAge("old"));
        assertFalse(LeadFieldGuard.validAge("999"));
        assertTrue(LeadFieldGuard.validGender("Female"));
        assertFalse(LeadFieldGuard.validGender("hi"));
        assertTrue(LeadFieldGuard.validLocation("Petaling Jaya"));
        assertTrue(LeadFieldGuard.validBudget("RM500-800"));
        assertTrue(LeadFieldGuard.validIc("901231-14-5678"));
        assertFalse(LeadFieldGuard.validIc("123"));
        assertFalse(LeadFieldGuard.validShortAnswer("hi"));
    }
}
