package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GoogleBusyBlockRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleCalendarServiceTest {

    private static final String RAW_INVALID_GRANT =
            "400 Bad Request: \"{<EOL>  \"error\": \"invalid_grant\",<EOL>  "
                    + "\"error_description\": \"Token has been expired or revoked.\"<EOL>}\"";

    private TenantRepository repo;
    private GoogleBusyBlockRepository busyRepo;
    private RestTemplate rest;
    private GoogleCalendarService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        repo = mock(TenantRepository.class);
        busyRepo = mock(GoogleBusyBlockRepository.class);
        rest = mock(RestTemplate.class);
        ModelKeyCrypto crypto = new ModelKeyCrypto("test-encryption-secret-123", "fallback-secret-123");
        GoogleProperties google = new GoogleProperties();
        google.setClientId("client-id");
        google.setClientSecret("client-secret");
        AppProperties app = new AppProperties();
        app.setPublicBaseUrl("https://antcore.ai");
        service = new GoogleCalendarService(google, app, repo, busyRepo, crypto, rest);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setGcalRefreshToken(crypto.encrypt("refresh-token"));
        when(repo.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void legacyRawInvalidGrantShowsNeedsReconnectNotRawJson() {
        tenant.setGcalSyncError(RAW_INVALID_GRANT);
        assertTrue(service.needsReconnect(tenant));
        String friendly = service.friendlySyncError(tenant);
        assertEquals(GoogleCalendarService.RECONNECT_MESSAGE, friendly);
        assertFalse(friendly.contains("{"));
        assertFalse(friendly.contains("<EOL>"));
        assertFalse(friendly.contains("invalid_grant"));
    }

    @Test
    void classifyInvalidGrantAnd401AsReconnect() {
        HttpClientErrorException invalidGrant = HttpClientErrorException.create(
                HttpStatus.BAD_REQUEST, "Bad Request", null,
                "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}"
                        .getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        assertEquals(GoogleCalendarService.RECONNECT_MESSAGE,
                GoogleCalendarService.classifyError(invalidGrant));

        HttpClientErrorException unauthorized = HttpClientErrorException.create(
                HttpStatus.UNAUTHORIZED, "Unauthorized", null,
                "{}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        assertEquals(GoogleCalendarService.RECONNECT_MESSAGE,
                GoogleCalendarService.classifyError(unauthorized));
    }

    @Test
    void classifyOtherFailuresWithoutRawDetail() {
        HttpClientErrorException forbidden = HttpClientErrorException.create(
                HttpStatus.FORBIDDEN, "Forbidden", null,
                "{\"error\":{\"message\":\"secret detail\"}}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        String message = GoogleCalendarService.classifyError(forbidden);
        assertTrue(message.contains("HTTP 403"));
        assertFalse(message.contains("secret detail"));

        String generic = GoogleCalendarService.classifyError(new RuntimeException("boom {raw}"));
        assertEquals(GoogleCalendarService.GENERIC_MESSAGE, generic);
    }

    @Test
    void expiredConnectionDoesNotKeepSyncing() {
        tenant.setGcalSyncError(GoogleCalendarService.RECONNECT_MESSAGE);
        assertEquals(0, service.pullBusy(tenant));
        // No Google call, no busy-block rewrite while waiting for reconnect.
        org.mockito.Mockito.verifyNoInteractions(rest);
        verify(busyRepo, never()).deleteByTenantId(any());
    }

    @Test
    void healthyConnectionIsNotNeedsReconnect() {
        tenant.setGcalSyncError(null);
        assertFalse(service.needsReconnect(tenant));
        assertNull(service.friendlySyncError(tenant));

        tenant.setGcalSyncError("Google Calendar sync failed (HTTP 503) — try Sync now.");
        assertFalse(service.needsReconnect(tenant));
        assertEquals("Google Calendar sync failed (HTTP 503) — try Sync now.",
                service.friendlySyncError(tenant));
    }

    @Test
    void authUrlRequestsOfflineConsentSoRefreshTokenIsIssued() {
        String url = service.buildAuthUrl(tenant);
        assertTrue(url.contains("access_type=offline"));
        assertTrue(url.contains("prompt=consent"));
    }
}
