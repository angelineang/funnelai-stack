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

    @SuppressWarnings("unchecked")
    private Map<String, Object> group(Map<String, Object> status, String name) {
        return (Map<String, Object>) ((Map<String, Object>) status.get("groups")).get(name);
    }

    @Test
    void groupScopesAndStateAreSeparate() {
        assertEquals("calendar", GoogleOAuthService.parseGroup("calendar"));
        assertEquals("business", GoogleOAuthService.parseGroup("business"));
        assertNull(GoogleOAuthService.parseGroup("all"));
        assertNull(GoogleOAuthService.parseGroup(null));
        String cal = service.buildGroupAuthUrl(tenant, "calendar");
        assertTrue(cal.contains("access_type=offline"));
        assertTrue(cal.contains("prompt=consent"));
        assertTrue(cal.contains("calendar.events"));
        assertFalse(cal.contains("webmasters.readonly"));
        assertFalse(cal.contains("business.manage"));
        assertTrue(cal.contains("google-group%3A7%3Acalendar"));
        String biz = service.buildGroupAuthUrl(tenant, "business");
        assertTrue(biz.contains("webmasters.readonly"));
        assertTrue(biz.contains("business.manage"));
        assertFalse(biz.contains("calendar.events"));
        assertTrue(biz.contains("google-group%3A7%3Abusiness"));
    }

    @Test
    void calendarConnectLeavesBusinessUntouched() {
        tenant.setGscRefreshToken(crypto.encrypt("legacy-gsc"));
        tenant.setGbpRefreshToken(crypto.encrypt("legacy-gbp"));
        stubTokenExchange();
        service.handleGroupCallback("code", 7L, "calendar");
        assertEquals("refresh-1", crypto.decrypt(tenant.getGcalRefreshToken()));
        assertEquals("legacy-gsc", crypto.decrypt(tenant.getGscRefreshToken()));
        assertEquals("legacy-gbp", crypto.decrypt(tenant.getGbpRefreshToken()));
        assertNull(tenant.getGoogleRefreshToken());
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, group(status, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
    }

    @Test
    void businessConnectLeavesCalendarUntouched() {
        tenant.setGcalRefreshToken(crypto.encrypt("legacy-cal"));
        stubTokenExchange();
        service.handleGroupCallback("code", 7L, "business");
        assertEquals("legacy-cal", crypto.decrypt(tenant.getGcalRefreshToken()));
        assertEquals("refresh-1", crypto.decrypt(tenant.getGscRefreshToken()));
        assertEquals("refresh-1", crypto.decrypt(tenant.getGbpRefreshToken()));
        assertNull(tenant.getGoogleRefreshToken());
    }

    @Test
    void statusStatesBothOnlyCalendarOnlyBusinessNone() {
        Map<String, Object> none = service.status(tenant);
        assertEquals(Boolean.FALSE, group(none, "calendar").get("connected"));
        assertEquals(Boolean.FALSE, group(none, "business").get("connected"));
        assertEquals(Boolean.FALSE, none.get("connected"));

        tenant.setGcalRefreshToken(crypto.encrypt("cal"));
        tenant.setGcalEmail("cal@example.com");
        Map<String, Object> onlyCal = service.status(tenant);
        assertEquals(Boolean.TRUE, group(onlyCal, "calendar").get("connected"));
        assertEquals("cal@example.com", group(onlyCal, "calendar").get("connectedEmail"));
        assertEquals(Boolean.FALSE, group(onlyCal, "business").get("connected"));

        tenant.setGcalRefreshToken(null);
        tenant.setGscRefreshToken(crypto.encrypt("gsc"));
        tenant.setGbpRefreshToken(crypto.encrypt("gbp"));
        Map<String, Object> onlyBiz = service.status(tenant);
        assertEquals(Boolean.FALSE, group(onlyBiz, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(onlyBiz, "business").get("connected"));

        tenant.setGcalRefreshToken(crypto.encrypt("cal"));
        Map<String, Object> both = service.status(tenant);
        assertEquals(Boolean.TRUE, group(both, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(both, "business").get("connected"));
    }

    @Test
    void oneGroupExpiredDoesNotAffectOther() {
        tenant.setGcalRefreshToken(crypto.encrypt("cal"));
        tenant.setGcalSyncError("invalid_grant token has been expired or revoked");
        tenant.setGscRefreshToken(crypto.encrypt("gsc"));
        tenant.setGbpRefreshToken(crypto.encrypt("gbp"));
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, group(status, "calendar").get("needsReconnect"));
        assertEquals(Boolean.FALSE, group(status, "business").get("needsReconnect"));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
        // Expiry is a status only: neither group's token is wiped.
        assertEquals("cal", crypto.decrypt(tenant.getGcalRefreshToken()));
        assertEquals("gsc", crypto.decrypt(tenant.getGscRefreshToken()));
    }

    @Test
    void unifiedConnectionMigratesIntoBothGroupsNoForcedReconnect() {
        // Old DB row: only the unified grant exists (feature columns empty).
        tenant.setGoogleAccessToken(crypto.encrypt("access-u"));
        tenant.setGoogleRefreshToken(crypto.encrypt("refresh-u"));
        tenant.setGoogleEmail("owner@example.com");
        tenant.setGoogleScopes(GoogleOAuthService.scopesFor(GoogleOAuthService.ALL_FEATURES));
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, group(status, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
        assertEquals("owner@example.com", group(status, "calendar").get("connectedEmail"));
        assertEquals("owner@example.com", group(status, "business").get("connectedEmail"));
        assertEquals("refresh-u", crypto.decrypt(tenant.getGcalRefreshToken()));
        assertEquals("refresh-u", crypto.decrypt(tenant.getGscRefreshToken()));
        assertEquals("refresh-u", crypto.decrypt(tenant.getGbpRefreshToken()));
    }

    @Test
    void unifiedMigrationRespectsDisabledAndGrantedScopes() {
        tenant.setGoogleRefreshToken(crypto.encrypt("refresh-u"));
        tenant.setGoogleScopes(GoogleOAuthService.scopesFor(
                Arrays.asList("calendar", "gsc")));
        tenant.setGoogleDisabledFeatures("calendar");
        Map<String, Object> status = service.status(tenant);
        // Disabled calendar is not refilled; gbp scope was never granted.
        assertEquals(Boolean.FALSE, group(status, "calendar").get("connected"));
        assertNull(tenant.getGcalRefreshToken());
        assertNull(tenant.getGbpRefreshToken());
        assertEquals("refresh-u", crypto.decrypt(tenant.getGscRefreshToken()));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
    }

    @Test
    void disconnectOneGroupKeepsOtherAndUnified() {
        tenant.setGoogleAccessToken(crypto.encrypt("access-u"));
        tenant.setGoogleRefreshToken(crypto.encrypt("refresh-u"));
        tenant.setGoogleEmail("owner@example.com");
        tenant.setGoogleScopes(GoogleOAuthService.scopesFor(GoogleOAuthService.ALL_FEATURES));
        service.disconnectGroup(tenant, "calendar");
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.FALSE, group(status, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
        assertNull(tenant.getGcalRefreshToken());
        assertEquals("refresh-u", crypto.decrypt(tenant.getGscRefreshToken()));
        // Status must not copy the unified grant back into calendar.
        assertNull(tenant.getGcalRefreshToken());
        service.disconnectGroup(tenant, "business");
        Map<String, Object> off = service.status(tenant);
        assertEquals(Boolean.FALSE, off.get("connected"));
        assertNull(tenant.getGoogleRefreshToken());
        assertNull(tenant.getGscRefreshToken());
        assertNull(tenant.getGbpRefreshToken());
    }

    @Test
    void duplicateGroupConnectReplacesTokenAndClearsReconnect() {
        tenant.setGcalSyncError("invalid_grant token has been expired or revoked");
        tenant.setGscRefreshToken(crypto.encrypt("gsc-keep"));
        stubTokenExchange();
        service.handleGroupCallback("code", 7L, "calendar");
        service.handleGroupCallback("code2", 7L, "calendar");
        assertNull(tenant.getGcalSyncError());
        assertEquals(Boolean.FALSE, group(service.status(tenant), "calendar").get("needsReconnect"));
        assertEquals("gsc-keep", crypto.decrypt(tenant.getGscRefreshToken()));
    }

    @Test
    void legacyUnifiedCallbackStillPreservesBothGroups() {
        stubTokenExchange();
        service.handleUnifiedCallback("code", 7L, GoogleOAuthService.ALL_FEATURES);
        Map<String, Object> status = service.status(tenant);
        assertEquals(Boolean.TRUE, group(status, "calendar").get("connected"));
        assertEquals(Boolean.TRUE, group(status, "business").get("connected"));
        assertTrue(ModelKeyCrypto.isEncrypted(tenant.getGoogleRefreshToken()));
    }

    @Test
    void groupLastSyncUsesOnlyThatGroupsFeatures() {
        tenant.setGcalRefreshToken(crypto.encrypt("cal"));
        tenant.setGscRefreshToken(crypto.encrypt("gsc"));
        tenant.setGbpRefreshToken(crypto.encrypt("gbp"));
        tenant.setGcalLastSyncAt(java.time.Instant.parse("2027-01-01T10:00:00Z"));
        tenant.setGscLastSyncAt(java.time.Instant.parse("2027-01-01T12:00:00Z"));
        tenant.setGbpLastSyncAt(java.time.Instant.parse("2027-01-01T11:00:00Z"));
        Map<String, Object> status = service.status(tenant);
        assertEquals("2027-01-01T10:00:00Z", group(status, "calendar").get("lastSyncedAt"));
        assertEquals("2027-01-01T12:00:00Z", group(status, "business").get("lastSyncedAt"));
    }
}
