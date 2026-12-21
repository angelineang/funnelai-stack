package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveIdsTest {

    @Test
    void masksMalaysianIcKeepingBirthdatePart() {
        assertEquals("901215-**-****", SensitiveIds.maskIc("901215-14-5528"));
        assertEquals("901215-**-****", SensitiveIds.maskIc("901215145528"));
        assertEquals("901215-**-****", SensitiveIds.maskIc(" 901215 14 5528 "));
    }

    @Test
    void masksGenericPassportLikeIdMiddle() {
        assertEquals("A1******89", SensitiveIds.maskIc("A123456789"));
        assertEquals("****", SensitiveIds.maskIc("AB12"));
    }

    @Test
    void blankStaysBlank() {
        assertNull(SensitiveIds.maskIc(null));
        assertEquals("", SensitiveIds.maskIc(""));
    }

    @Test
    void sensitiveLabels() {
        assertTrue(SensitiveIds.sensitiveLabel("ic"));
        assertTrue(SensitiveIds.sensitiveLabel("What is your IC number?"));
        assertTrue(SensitiveIds.sensitiveLabel("Passport no"));
        assertTrue(SensitiveIds.sensitiveLabel("身份证号码"));
        assertFalse(SensitiveIds.sensitiveLabel("occupation"));
        assertFalse(SensitiveIds.sensitiveLabel("price"));
    }
}
