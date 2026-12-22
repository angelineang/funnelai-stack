package com.clinicbot.service;

import com.clinicbot.config.IntegrationProperties;
import com.clinicbot.domain.IntegrationConnection;
import com.clinicbot.domain.IntegrationSyncLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PublicApiKey;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.IntegrationConnectionRepository;
import com.clinicbot.repository.IntegrationRecordRepository;
import com.clinicbot.repository.IntegrationSyncLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PublicApiKeyRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Integrations: encrypted secrets, no fake connected, signed webhooks, API keys. */
class IntegrationServiceTest {

    private final List<IntegrationConnection> conns = new ArrayList<IntegrationConnection>();
    private final List<IntegrationSyncLog> logStore = new ArrayList<IntegrationSyncLog>();
    private final List<PublicApiKey> keys = new ArrayList<PublicApiKey>();
    private final List<Lead> leadStore = new ArrayList<Lead>();
    private final AtomicLong ids = new AtomicLong(1L);
    private Tenant tenant;
    private IntegrationService service;
    private RestTemplate http;

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setName("Demo");

        IntegrationConnectionRepository connRepo = mock(IntegrationConnectionRepository.class);
        when(connRepo.save(any(IntegrationConnection.class))).thenAnswer(inv -> {
            IntegrationConnection c = inv.getArgument(0);
            if (c.getId() == null) { c.setId(ids.getAndIncrement()); conns.add(c); }
            return c;
        });
        when(connRepo.findByIdAndTenantId(anyLong(), eq(7L))).thenAnswer(inv ->
                conns.stream().filter(c -> c.getId().equals(inv.getArgument(0))).findFirst());
        when(connRepo.findById(anyLong())).thenAnswer(inv ->
                conns.stream().filter(c -> c.getId().equals(inv.getArgument(0))).findFirst());
        when(connRepo.findByTenantIdOrderByProviderAscIdAsc(7L)).thenAnswer(inv -> new ArrayList<IntegrationConnection>(conns));
        when(connRepo.findByTenantIdAndProviderInAndEnabledTrue(eq(7L), any())).thenAnswer(inv -> new ArrayList<IntegrationConnection>(conns));

        IntegrationSyncLogRepository logRepo = mock(IntegrationSyncLogRepository.class);
        when(logRepo.save(any(IntegrationSyncLog.class))).thenAnswer(inv -> {
            IntegrationSyncLog l = inv.getArgument(0);
            if (l.getId() == null) { l.setId(ids.getAndIncrement()); logStore.add(l); }
            return l;
        });

        PublicApiKeyRepository keyRepo = mock(PublicApiKeyRepository.class);
        when(keyRepo.save(any(PublicApiKey.class))).thenAnswer(inv -> {
            PublicApiKey k = inv.getArgument(0);
            if (k.getId() == null) { k.setId(ids.getAndIncrement()); keys.add(k); }
            return k;
        });
        when(keyRepo.findByKeyHashAndRevokedAtIsNull(anyString())).thenAnswer(inv ->
                keys.stream().filter(k -> k.getKeyHash().equals(inv.getArgument(0)) && k.getRevokedAt() == null).findFirst());

        LeadRepository leadRepo = mock(LeadRepository.class);
        when(leadRepo.save(any(Lead.class))).thenAnswer(inv -> {
            Lead l = inv.getArgument(0);
            if (l.getId() == null) { l.setId(ids.getAndIncrement()); leadStore.add(l); }
            return l;
        });
        when(leadRepo.findByTenantIdAndWaUser(eq(7L), anyString())).thenAnswer(inv ->
                leadStore.stream().filter(l -> l.getWaUser().equals(inv.getArgument(1))).findFirst());

        TenantRepository tenantRepo = mock(TenantRepository.class);
        when(tenantRepo.findById(7L)).thenReturn(Optional.of(tenant));

        http = mock(RestTemplate.class);
        service = new IntegrationService(connRepo, logRepo, mock(IntegrationRecordRepository.class),
                keyRepo, leadRepo, mock(BookingRequestRepository.class), tenantRepo,
                new ModelKeyCrypto("test-encryption-secret-123456", ""),
                new IntegrationProperties(), http);
    }

    private Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    @Test
    void secretsEncryptedAndNeverReturned() {
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "shopify",
                "config", body("shopDomain", "demo-store.myshopify.com"),
                "secrets", body("accessToken", "shpat_secretvalue")));
        assertEquals("NOT_CONNECTED", out.get("status"));
        assertFalse(out.toString().contains("shpat_secretvalue"));
        IntegrationConnection stored = conns.get(0);
        assertTrue(stored.getSecretEncrypted().startsWith("enc:"));
        assertFalse(stored.getSecretEncrypted().contains("shpat_secretvalue"));
        @SuppressWarnings("unchecked")
        Map<String, Object> secretSet = (Map<String, Object>) out.get("secretSet");
        assertEquals(Boolean.TRUE, secretSet.get("accessToken"));
    }

    @Test
    void missingConfigIsHonestNotConnected() {
        Map<String, Object> out = service.saveConnection(tenant, null, body("provider", "hubspot"));
        Long id = (Long) out.get("id");
        Map<String, Object> test = service.testConnection(tenant, id);
        assertEquals(Boolean.FALSE, test.get("ok"));
        assertTrue(String.valueOf(test.get("message")).contains("missing"));
        assertNotEquals("CONNECTED", conns.get(0).getStatus());
        assertEquals(1, logStore.size());
        assertEquals("FAILED", logStore.get(0).getStatus());
    }

    @Test
    void shopifyDomainAndSsrfGuards() {
        assertThrows(IllegalArgumentException.class, () -> service.saveConnection(tenant, null, body(
                "provider", "shopify", "config", body("shopDomain", "evil.example.com"))));
        assertThrows(IllegalArgumentException.class, () -> service.saveConnection(tenant, null, body(
                "provider", "webhook", "config", body("webhookUrl", "https://127.0.0.1/hook"))));
        assertThrows(IllegalArgumentException.class, () -> service.saveConnection(tenant, null, body(
                "provider", "webhook", "config", body("webhookUrl", "http://hooks.zapier.com/x"))));
    }

    @Test
    void webhookTestDeliversSignedAndConnectsOnlyOnSuccess() {
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("ok"));
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "zapier",
                "config", body("webhookUrl", "https://hooks.zapier.com/hooks/catch/1/abc", "events", "lead.created")));
        assertTrue(String.valueOf(out.get("webhookSecretOnce")).startsWith("whsec_"));
        Map<String, Object> test = service.testConnection(tenant, (Long) out.get("id"));
        assertEquals(Boolean.TRUE, test.get("ok"));
        assertEquals("CONNECTED", conns.get(0).getStatus());
    }

    @Test
    void inboundRequiresValidSignatureThenCreatesLeadOnce() {
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "webhook", "config", body("webhookUrl", "https://example.com/hook")));
        Long id = (Long) out.get("id");
        String secret = String.valueOf(out.get("webhookSecretOnce"));
        String raw = "{\"name\":\"Aisha\",\"phone\":\"+60123456789\",\"interest\":\"facial\"}";
        assertThrows(SecurityException.class, () -> service.inbound(id, raw, "sha256=deadbeef", null));
        String sig = "sha256=" + IntegrationService.hmacHex(secret, raw);
        Map<String, Object> ok = service.inbound(id, raw, sig, null);
        assertEquals(Boolean.TRUE, ok.get("leadCreated"));
        Map<String, Object> again = service.inbound(id, raw, sig, null);
        assertEquals(Boolean.FALSE, again.get("leadCreated"));
        assertEquals(1, leadStore.size());
    }

    @Test
    void apiKeyHashedScopedAndRateLimited() {
        Map<String, Object> out = service.createApiKey(tenant, body(
                "name", "Website", "scopes", Arrays.asList("leads:read"), "rateLimitPerMin", 2));
        String raw = String.valueOf(out.get("apiKeyOnce"));
        assertTrue(raw.startsWith("ak_live_"));
        assertFalse(keys.get(0).getKeyHash().contains(raw));
        assertEquals(IntegrationService.sha256Hex(raw), keys.get(0).getKeyHash());
        service.authenticate(raw, "leads:read");
        assertThrows(SecurityException.class, () -> service.authenticate(raw, "leads:write"));
        service.authenticate(raw, "leads:read");
        assertThrows(IntegrationService.RateLimitException.class,
                () -> service.authenticate(raw, "leads:read"));
        assertThrows(SecurityException.class, () -> service.authenticate("ak_live_wrong", "leads:read"));
    }

    @Test
    void googleSheetsMissingConfigListsWhatIsNeeded() {
        Map<String, Object> out = service.saveConnection(tenant, null, body("provider", "google_sheets"));
        @SuppressWarnings("unchecked")
        List<String> missing = (List<String>) out.get("missing");
        assertTrue(missing.contains("spreadsheetId"));
        assertTrue(missing.toString().contains("serviceAccountJson"));
        assertEquals(Collections.emptyList(), service.missingConfig(conns.get(0)).isEmpty()
                ? Collections.singletonList("x") : Collections.emptyList());
    }
}
