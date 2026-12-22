package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WidgetServiceTest {

    @Test
    void domainAllowlist() {
        assertTrue(WidgetService.domainAllowed(null, "https://anything.com", "antcore.ai"));
        assertTrue(WidgetService.domainAllowed("", "https://anything.com", "antcore.ai"));
        assertTrue(WidgetService.domainAllowed("example.com", "https://example.com", "antcore.ai"));
        assertTrue(WidgetService.domainAllowed("example.com", "https://www.example.com", "antcore.ai"));
        assertTrue(WidgetService.domainAllowed("*.example.com", "https://shop.example.com", "antcore.ai"));
        assertTrue(WidgetService.domainAllowed("*.example.com", "https://example.com", "antcore.ai"));
        assertFalse(WidgetService.domainAllowed("example.com", "https://evil.com", "antcore.ai"));
        assertFalse(WidgetService.domainAllowed("example.com", "https://example.com.evil.com", "antcore.ai"));
        assertFalse(WidgetService.domainAllowed("example.com", null, "antcore.ai"));
        // Hosted booking page origin always allowed.
        assertTrue(WidgetService.domainAllowed("example.com", "https://antcore.ai", "antcore.ai"));
    }

    @Test
    void normalizeDomainsDropsJunk() {
        assertEquals("example.com,*.shop.com.my",
                WidgetService.normalizeDomains("https://Example.com/path\n*.shop.com.my, not a domain, example.com"));
        assertNull(WidgetService.normalizeDomains("  \n "));
        assertNull(WidgetService.normalizeDomains("localhost"));
    }

    @Test
    void brandingValidation() {
        assertEquals("#d8b46a", WidgetService.validColor("#D8B46A", "#000000"));
        assertEquals("#0b1426", WidgetService.validColor("red;evil", "#0b1426"));
        assertEquals("#0b1426", WidgetService.validColor(null, "#0b1426"));
        assertEquals("https://x.com/logo.png", WidgetService.validLogoUrl("https://x.com/logo.png"));
        assertNull(WidgetService.validLogoUrl("javascript:alert(1)"));
        assertNull(WidgetService.validLogoUrl(""));
    }

    @Test
    void spamChecks() {
        assertTrue(WidgetService.looksSpam("hi", "filled-honeypot"));
        assertFalse(WidgetService.looksSpam("I want to book tomorrow", ""));
        assertTrue(WidgetService.looksSpam("a http://x http://y http://z http://w", null));
        assertFalse(WidgetService.looksSpam("see https://example.com", null));
    }

    @Test
    void rateLimit() {
        WidgetService service = new WidgetService(null);
        assertTrue(service.allow("chat:1:1.2.3.4", 2, 60000L));
        assertTrue(service.allow("chat:1:1.2.3.4", 2, 60000L));
        assertFalse(service.allow("chat:1:1.2.3.4", 2, 60000L));
        assertTrue(service.allow("chat:1:5.6.7.8", 2, 60000L));
    }

    @Test
    void snippetAndBookingUrl() {
        assertEquals("<script src=\"https://antcore.ai/widget.js\" data-antcore-key=\"wk_abc\" async></script>",
                WidgetService.snippet("https://antcore.ai/", "wk_abc"));
        assertEquals("https://antcore.ai/book/wk_abc",
                WidgetService.bookingUrl("https://antcore.ai", "wk_abc"));
    }

    @Test
    void webUserBounded() {
        assertEquals("web:session-123", WidgetService.webUser("session-123"));
        assertNull(WidgetService.webUser("short"));
        assertNull(WidgetService.webUser(null));
        String longId = WidgetService.webUser("abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789");
        assertTrue(longId.length() <= 64);
    }

    @Test
    void websiteChannelRouting() {
        assertEquals("website", ChannelRouting.resolve(null, "web:session-123"));
        assertEquals("website", ChannelRouting.normalize("widget"));
    }
}
