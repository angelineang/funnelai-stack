package com.clinicbot.service;

import com.clinicbot.domain.TelemetryLog;
import com.clinicbot.repository.TelemetryLogRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelemetryServiceTest {

    @AfterEach
    void clearContext() {
        TelemetryContext.clear();
    }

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
        assertEquals(TelemetryService.API_REQ, TelemetryService.classify("POST", "/webhooks/meta/whatsapp"));
        assertEquals(TelemetryService.API_REQ, TelemetryService.classify("GET", "/webhooks/meta/whatsapp"));
    }

    @Test
    void requestIsRqiAndResponseIsRpo() {
        assertEquals("RQI", TelemetryService.auditType("API_REQ"));
        assertEquals("RQI", TelemetryService.auditType("rqi"));
        assertEquals("RPO", TelemetryService.auditType("API_RES"));
        assertEquals("RPO", TelemetryService.auditType("RPO"));
        assertEquals("CONFIG", TelemetryService.auditType("CONFIG"));
        assertEquals("HTTP_REQ", TelemetryService.externalAuditType("API_REQ"));
        assertEquals("HTTP_RES", TelemetryService.externalAuditType("API_RES"));
        assertEquals("HTTP_REQ", TelemetryService.displayAuditType("RQI", "https://graph.facebook.com/v19.0/1/messages", "POST"));
        assertEquals("HTTP_RES", TelemetryService.displayAuditType("RPO", "phone-id", "OUT"));
        assertEquals("RQI", TelemetryService.displayAuditType("API_REQ", "/api/settings/intake/nuvo", "PUT"));
    }

    @Test
    void timeFilterIsInclusiveMalaysiaTime() {
        assertEquals(TelemetryService.OPEN_START, TelemetryService.rangeStart(""));
        assertEquals(TelemetryService.OPEN_END, TelemetryService.rangeEnd(null));
        assertEquals(Instant.parse("2026-12-15T21:27:00Z"), TelemetryService.rangeStart("2026-12-16T05:27"));
        assertEquals(Instant.parse("2026-12-15T21:27:59Z"), TelemetryService.rangeEnd("2026-12-16T05:27"));
        assertEquals(Instant.parse("2026-12-15T21:27:00Z"), TelemetryService.rangeStart("2026-12-16T05:27:00+08:00"));
    }

    @Test
    void moduleFromPath() {
        assertEquals(TelemetryService.MODULE_WHATSAPP, TelemetryService.moduleFromPath("/api/channels/nuvo/whatsapp"));
        assertEquals(TelemetryService.MODULE_WHATSAPP, TelemetryService.moduleFromPath("/webhooks/meta/whatsapp"));
        assertEquals(TelemetryService.MODULE_SOCIAL, TelemetryService.moduleFromPath("/api/social/schedule"));
        assertEquals(TelemetryService.MODULE_PAYMENT, TelemetryService.moduleFromPath("/api/billing/checkout"));
        assertEquals(TelemetryService.MODULE_SETTINGS, TelemetryService.moduleFromPath("/api/settings/intake/nuvo"));
        assertEquals(TelemetryService.MODULE_INBOX, TelemetryService.moduleFromPath("/api/inbox/nuvo/reply"));
    }

    @Test
    void apiNameIsMethodPlusPath() {
        assertEquals("PUT /api/settings/intake/nuvo", TelemetryService.apiName("PUT", "/api/settings/intake/nuvo"));
        assertEquals("POST graph.facebook.com/v19.0/123/messages",
                TelemetryService.externalApiName("POST", "https://graph.facebook.com/v19.0/123/messages"));
    }

    @Test
    void facebookCommentReplyNameFitsTheWidenedActionColumn() {
        String name = TelemetryService.externalApiName("POST",
                "https://graph.facebook.com/v21.0/122100000000000000_122100000000000001/comments");
        assertTrue(name.length() > 64, name);
        assertTrue(name.length() <= 128, name);
        assertEquals("POST graph.facebook.com/v21.0/122100000000000000_122100000000000001/comments", name);
    }

    @Test
    void sourceAndModuleFromExternalUrl() {
        assertEquals("meta", TelemetryService.sourceFromUrl("https://graph.facebook.com/v19.0/x/messages"));
        assertEquals("openai", TelemetryService.sourceFromUrl("https://api.openai.com/v1/chat/completions"));
        assertEquals(TelemetryService.MODULE_LLM,
                TelemetryService.moduleFromExternalUrl("https://api.openai.com/v1/chat/completions"));
        assertEquals(TelemetryService.MODULE_WHATSAPP,
                TelemetryService.moduleFromExternalUrl("https://graph.facebook.com/v19.0/123/messages"));
    }

    @Test
    void parseErrorReadsCodeAndReason() {
        TelemetryService.ParsedError parsed = TelemetryService.parseError(
                "{\"error\":{\"message\":\"Invalid OAuth\",\"code\":190}}", 400);
        assertEquals("190", parsed.code);
        assertTrue(parsed.reason.contains("Invalid OAuth") || parsed.reason.contains("error"));
    }

    @Test
    void applyHttpErrorSetsFields() {
        TelemetryLog row = new TelemetryLog();
        TelemetryService.applyHttpError(row, 500, "{\"error\":\"boom\"}", "meta");
        assertEquals("500", row.getErrorCode());
        assertNotNull(row.getErrorReason());
        assertEquals("meta", row.getErrorSource());
    }

    @Test
    void resolveDeviceIpPrefersForwardedFor() {
        assertEquals("203.0.113.9", TelemetryContext.resolveDeviceIp("203.0.113.9, 10.0.0.1", "127.0.0.1"));
        assertEquals("127.0.0.1", TelemetryContext.resolveDeviceIp(null, "127.0.0.1"));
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
        String ic = TelemetryService.redact("{\"ic\":\"901231-14-5678\",\"note\":\"901231-14-5678\"}");
        assertTrue(!ic.contains("5678"));
        assertTrue(ic.contains("901231-**-****"));
    }

    @Test
    void previewClips() {
        assertEquals("hello", TelemetryService.preview("hello", 10));
        assertTrue(TelemetryService.preview("abcdefghijklmnop", 8).endsWith("…"));
    }

    @Test
    void aFailedLogWriteDoesNotEscape() {
        TelemetryLogRepository logs = mock(TelemetryLogRepository.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        doThrow(new DataIntegrityViolationException("value too long")).when(logs).save(any(TelemetryLog.class));
        TelemetryService service = new TelemetryService(logs, mock(TenantRepository.class), null, transactions);

        assertDoesNotThrow(new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                service.recordExternalHop("API_REQ", "POST",
                        "https://graph.facebook.com/v21.0/1/comments", "message=hi", 0, "meta");
            }
        });
        verify(transactions).rollback(status);
    }
}
