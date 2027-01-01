package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleOAuthServiceTest {

    private TenantRepository repo;
    private RestTemplate rest;
    private ModelKeyCrypto crypto;
    private GoogleOAuthService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        repo = mock(TenantRepository.class);
        rest = mock(RestTemplate.class);
        crypto = new ModelKeyCrypto("test-encryption-secret-123", "fallback-secret-123");
        GoogleProperties google = new GoogleProperties();
        google.setClientId("client-id");
        google.setClientSecret("client-secret");
        AppProperties app = new AppProperties();
        app.setPublicBaseUrl("https://antcore.ai");
        service = new GoogleOAuthService(google, app, repo, crypto, rest);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        when(repo.findById(7L)).thenReturn(Optional.of(tenant));
        when(repo.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @SuppressWarnings("unchecked")
    private void stubTokenExchange() {
        Map<String, Object> resp = new HashMap<String, Object>();
        resp.put("access_token", "access-1");
        resp.put("refresh_token", "refresh-1");
        resp.put("expires_in", 3600);
        resp.put("scope", GoogleOAuthService.scopesFor(GoogleOAuthService.ALL_FEATURES));
        when(rest.postForObject(any(String.class), any(), eq(Map.class))).thenReturn(resp);
        // userinfo lookup fails soft (mock returns null body via exception path is fine)
        when(rest.exchange(any(String.class), any(), any(), eq(Map.class)))
                .thenThrow(new RuntimeException("no userinfo in test"));
    }

    @Test
    void parseFeaturesPartialAndFallback() {
        assertEquals(Arrays.asList("calendar", "gbp"), GoogleOAuthService.parseFeatures("calendar,gbp"));
        assertEquals(GoogleOAuthService.ALL_FEATURES, GoogleOAuthService.parseFeatures(""));
        assertEquals(GoogleOAuthService.ALL_FEATURES, GoogleOAuthService.parseFeatures("bogus"));
        String scopes = GoogleOAuthService.scopesFor(Arrays.asList("gsc"));
        assertTrue(scopes.contains("webmasters.readonly"));
        assertFalse(scopes.contains("business.manage"));
        assertTrue(scopes.contains("openid"));
    }

    @Test
    void unifiedCallbackWritesSelectedFeaturesAndKeepsLegacyFallback() {
        tenant.setGbpRefreshToken(crypto.encrypt("legacy-gbp-refresh"));
        tenant.setGbpEmail("old@example.com");
        stubTokenExchange();
        service.handleUnifiedCallback("code", 7L, Arrays.asList("calendar", "gsc"));
        // Selected features share the unified grant (encrypted).
        assertEquals("refresh-1", crypto.decrypt(tenant.getGcalRefreshToken()));
        assertEquals("refresh-1", crypto.decrypt(tenant.getGscRefreshToken()));
        assertEquals("refresh-1", crypto.decrypt(tenant.getGoogleRefreshToken()));
        assertTrue(ModelKeyCrypto.isEncrypted(tenant.getGoogleRefreshToken()));
        // Unselected feature keeps its legacy token.
        assertEquals("legacy-gbp-refresh", crypto.decrypt(tenant.getGbpRefreshToken()));
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, status.get("connected"));
        assertEquals(Boolean.TRUE, status.get("unified"));
        Map<?, ?> features = (Map<?, ?>) status.get("features");
        assertEquals("unified", ((Map<?, ?>) features.get("calendar")).get("source"));
        assertEquals("legacy", ((Map<?, ?>) features.get("gbp")).get("source"));
    }

    @Test
    void duplicateConnectReplacesTokenAndClearsReconnect() {
        tenant.setGcalSyncError("invalid_grant token has been expired or revoked");
        stubTokenExchange();
        service.handleUnifiedCallback("code", 7L, GoogleOAuthService.ALL_FEATURES);
        service.handleUnifiedCallback("code2", 7L, GoogleOAuthService.ALL_FEATURES);
        assertNull(tenant.getGcalSyncError());
        assertEquals(Boolean.FALSE, service.status(tenant).get("needsReconnect"));
    }

    @Test
    void legacyOnlyStatusAndRevokedNeedsReconnect() {
        tenant.setGscRefreshToken(crypto.encrypt("legacy-gsc"));
        tenant.setGscEmail("nuvo@example.com");
        tenant.setGscSyncError("Google connection expired — reconnect");
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, status.get("connected"));
        assertEquals(Boolean.FALSE, status.get("unified"));
        assertEquals("nuvo@example.com", status.get("connectedEmail"));
        assertEquals(Boolean.TRUE, status.get("needsReconnect"));
    }

    @Test
    void disableFeatureAndDisconnectAll() {
        stubTokenExchange();
        service.handleUnifiedCallback("code", 7L, GoogleOAuthService.ALL_FEATURES);
        service.disableFeature(tenant, "gbp");
        Map<?, ?> features = (Map<?, ?>) service.status(tenant).get("features");
        assertEquals(Boolean.FALSE, ((Map<?, ?>) features.get("gbp")).get("connected"));
        assertEquals(Boolean.TRUE, ((Map<?, ?>) features.get("gbp")).get("disabled"));
        assertEquals(Boolean.TRUE, ((Map<?, ?>) features.get("calendar")).get("connected"));
        service.disconnectAll(tenant);
        assertEquals(Boolean.FALSE, service.status(tenant).get("connected"));
        assertNull(tenant.getGoogleRefreshToken());
        assertNull(tenant.getGcalRefreshToken());
    }

    @Test
    void statusExposesLatestRealFeatureSyncOnly() {
        tenant.setGcalRefreshToken(crypto.encrypt("cal"));
        tenant.setGscRefreshToken(crypto.encrypt("gsc"));
        tenant.setGcalLastSyncAt(java.time.Instant.parse("2027-01-01T10:00:00Z"));
        tenant.setGscLastSyncAt(java.time.Instant.parse("2027-01-01T12:00:00Z"));
        // GBP has a newer stamp but is not connected: must not count.
        tenant.setGbpLastSyncAt(java.time.Instant.parse("2027-01-01T13:00:00Z"));
        Map<String, Object> status = service.status(tenant);
        assertEquals("2027-01-01T12:00:00Z", status.get("lastSyncedAt"));
        Map<?, ?> features = (Map<?, ?>) status.get("features");
        assertEquals("2027-01-01T10:00:00Z", ((Map<?, ?>) features.get("calendar")).get("lastSyncedAt"));
        assertNull(((Map<?, ?>) features.get("gbp")).get("lastSyncedAt"));
    }

    @Test
    void authUrlRequestsOfflineConsentAndSelectedScopes() {
        String url = service.buildUnifiedAuthUrl(tenant, Arrays.asList("calendar"));
        assertTrue(url.contains("access_type=offline"));
        assertTrue(url.contains("prompt=consent"));
        assertTrue(url.contains("calendar.events"));
        assertFalse(url.contains("business.manage"));
        assertTrue(url.contains("google%3A7%3Acalendar"));
    }
}
