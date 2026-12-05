package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhoneNumbersTest {

    @Test
    void localAndInternationalFormsAreTheSameNumber() {
        assertEquals("60123456789", PhoneNumbers.canonical("012-345 6789"));
        assertEquals("60123456789", PhoneNumbers.canonical("+60 12-345 6789"));
        assertEquals("60123456789", PhoneNumbers.canonical("60123456789"));
        assertEquals("60123456789", PhoneNumbers.canonical("my number is 0123456789"));
        assertTrue(PhoneNumbers.same("0123456789", "+60123456789"));
        assertFalse(PhoneNumbers.same("0123456789", "0123456780"));
    }

    @Test
    void textThatIsNotAPhoneIsRejected() {
        assertNull(PhoneNumbers.canonical(null));
        assertNull(PhoneNumbers.canonical(""));
        assertNull(PhoneNumbers.canonical("later"));
        assertNull(PhoneNumbers.canonical("12345"));
        assertNull(PhoneNumbers.canonical("call me after 5"));
        assertNull(PhoneNumbers.canonical("7248104651239876"));
        assertFalse(PhoneNumbers.same(null, null));
    }

    @Test
    void storedFormsCoverTheWaysANumberIsSaved() {
        assertEquals(java.util.Arrays.asList("60123456789", "+60123456789", "0123456789"),
                PhoneNumbers.storedForms("60123456789"));
        assertEquals(java.util.Arrays.asList("6591234567", "+6591234567"),
                PhoneNumbers.storedForms("6591234567"));
    }
}
