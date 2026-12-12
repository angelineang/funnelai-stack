package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetryServiceTest {

    @Test
    void classifiesConfigAndEventPaths() {
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("PUT", "/api/settings/intake/nuvo"));
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("PUT", "/api/engine/nuvo/keys/openai"));
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("POST", "/api/channels/nuvo/whatsapp"));
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("POST", "/api/ingest/file"));
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("PUT", "/api/admin/routing-rules"));
        assertEquals(TelemetryService.EVENT, TelemetryService.classify("POST", "/api/inbox/nuvo/handover/clear"));
        assertEquals(TelemetryService.EVENT, TelemetryService.classify("POST", "/api/inbox/nuvo/rate"));
        assertEquals(TelemetryService.EVENT, TelemetryService.classify("POST", "/api/funnel/nuvo/convert"));
        assertEquals(TelemetryService.CONFIG, TelemetryService.classify("POST", "/api/funnel/nuvo/template"));
        assertEquals(TelemetryService.EVENT, TelemetryService.classify("POST", "/api/billing/checkout"));
        assertNull(TelemetryService.classify("GET", "/api/settings/intake/nuvo"));
        assertNull(TelemetryService.classify("POST", "/api/ask"));
        assertNull(TelemetryService.classify("POST", "/api/telemetry/nuvo"));
        assertNull(TelemetryService.classify("POST", "/webhooks/meta/whatsapp"));
    }

    @Test
    void moduleFromPath() {
        assertEquals(TelemetryService.MODULE_WHATSAPP, TelemetryService.moduleFromPath("/api/channels/nuvo/whatsapp"));
        assertEquals(TelemetryService.MODULE_SOCIAL, TelemetryService.moduleFromPath("/api/social/schedule"));
        assertEquals(TelemetryService.MODULE_PAYMENT, TelemetryService.moduleFromPath("/api/billing/checkout"));
        assertEquals(TelemetryService.MODULE_SETTINGS, TelemetryService.moduleFromPath("/api/settings/intake/nuvo"));
        assertEquals(TelemetryService.MODULE_INBOX, TelemetryService.moduleFromPath("/api/inbox/nuvo/reply"));
    }

    @Test
    void tenantCodeFromDetail() {
        assertEquals("nuvo", TelemetryService.tenantCodeFromDetail("{\"tenantCode\":\"nuvo\",\"caption\":\"hi\"}"));
        assertNull(TelemetryService.tenantCodeFromDetail("{\"caption\":\"hi\"}"));
    }

    @Test
    void redactsSecrets() {
        String redacted = TelemetryService.redact("{\"apiKey\":\"sk-secret\",\"password\":\"hunter2\",\"name\":\"ok\"}");
        assertTrue(redacted.contains("***"));
        assertTrue(redacted.contains("\"name\":\"ok\""));
        assertTrue(!redacted.contains("sk-secret"));
        assertTrue(!redacted.contains("hunter2"));
    }

    @Test
    void previewClips() {
        assertEquals("hello", TelemetryService.preview("hello", 10));
        assertTrue(TelemetryService.preview("abcdefghijklmnop", 8).endsWith("…"));
    }
}
