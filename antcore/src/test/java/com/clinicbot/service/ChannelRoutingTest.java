package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChannelRoutingTest {

    private static Lead lead(String channel, String source) {
        Lead lead = new Lead();
        lead.setChannel(channel);
        lead.setReferralSource(source);
        return lead;
    }

    @Test
    void facebookLeadNeverResolvesToWhatsApp() {
        // 16-digit PSID: longer than any E.164 phone number.
        assertEquals("facebook", ChannelRouting.resolve(lead("facebook", "Facebook Messenger"),
                "1234567890123456"));
        assertFalse(ChannelRouting.isWhatsApp(lead("facebook", null), "1234567890123456"));
    }

    @Test
    void instagramLeadNeverResolvesToWhatsApp() {
        assertEquals("instagram", ChannelRouting.resolve(lead("instagram", "Instagram"),
                "12345678901234567"));
        assertEquals("instagram", ChannelRouting.resolve(lead(null, null), "ig-comment:vivy"));
        assertEquals("facebook", ChannelRouting.resolve(lead(null, null), "fb-comment:123"));
    }

    @Test
    void sourceDecidesWhenChannelBlank() {
        assertEquals("facebook", ChannelRouting.resolve(lead("", "Facebook Messenger"),
                "1234567890123456"));
        assertEquals("instagram", ChannelRouting.resolve(lead(null, "Instagram"),
                "12345678901234567"));
    }

    @Test
    void unknownLongIdIsNotGuessedAsWhatsApp() {
        assertNull(ChannelRouting.resolve(lead(null, null), "1234567890123456"));
        assertNull(ChannelRouting.resolve(null, "1234567890123456"));
    }

    @Test
    void phoneLikeIdIsWhatsApp() {
        assertEquals("whatsapp", ChannelRouting.resolve(lead("whatsapp", null), "60123456789"));
        assertEquals("whatsapp", ChannelRouting.resolve(lead(null, null), "60123456789"));
        assertTrue(ChannelRouting.isPhoneLike("+60123456789"));
        assertFalse(ChannelRouting.isPhoneLike("1234567890123456"));
    }
}
