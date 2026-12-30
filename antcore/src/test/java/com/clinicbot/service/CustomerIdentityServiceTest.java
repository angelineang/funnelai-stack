package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CustomerIdentityServiceTest {

    private Lead lead(String name, String channel, String waUser, String phone) {
        Lead lead = new Lead();
        lead.setName(name);
        lead.setChannel(channel);
        lead.setWaUser(waUser);
        lead.setPhone(phone);
        return lead;
    }

    @Test
    void strongPhoneNormalizesMalaysianPrefixes() {
        Lead fb = lead("Angeline Ang", "facebook", "psid-1", "012-345 6789");
        Lead wa = lead("Angeline Ang", "whatsapp", "60123456789", null);
        assertEquals(CustomerIdentityService.phoneOf(fb), CustomerIdentityService.phoneOf(wa));
    }

    @Test
    void facebookPsidIsNeverAPhone() {
        Lead fb = lead("Darryl Lim", "facebook", "1234567890123", null);
        assertNull(CustomerIdentityService.phoneOf(fb));
    }

    @Test
    void weakMatchSameAndSimilarNamesOnly() {
        assertNotNull(CustomerIdentityService.weakReason(
                lead("Angeline Ang", "facebook", "a", null),
                lead("Angeline Ang", "whatsapp", "b", null)));
        assertNotNull(CustomerIdentityService.weakReason(
                lead("Darryl Lim", "facebook", "a", null),
                lead("Darryl", "whatsapp", "b", null)));
        assertNull(CustomerIdentityService.weakReason(
                lead("Darryl Lim", "facebook", "a", null),
                lead("Eric Cslim", "whatsapp", "b", null)));
        assertNull(CustomerIdentityService.weakReason(
                lead("Unknown customer", "facebook", "a", null),
                lead("Unknown customer", "whatsapp", "b", null)));
    }
}
