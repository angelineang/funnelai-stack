package com.clinicbot.service;

import com.clinicbot.config.IntegrationProperties;
import com.clinicbot.domain.BookingRequest;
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
    private final List<BookingRequest> bookingStore = new ArrayList<BookingRequest>();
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
        when(logRepo.findByIdAndTenantId(anyLong(), eq(7L))).thenAnswer(inv ->
                logStore.stream().filter(l -> l.getId().equals(inv.getArgument(0))).findFirst());
        when(logRepo.findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(anyString(), any(), any()))
                .thenAnswer(inv -> logStore.stream()
                        .filter(l -> "FAILED".equals(l.getStatus()) && l.getNextRetryAt() != null
                                && !l.getNextRetryAt().isAfter((java.time.Instant) inv.getArgument(1)))
                        .collect(java.util.stream.Collectors.toList()));
        when(logRepo.countByTenantIdAndStatusAndNextRetryAtIsNotNull(eq(7L), anyString()))
                .thenAnswer(inv -> logStore.stream()
                        .filter(l -> l.getNextRetryAt() != null).count());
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
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenAnswer(inv -> new ArrayList<Lead>(leadStore));

        BookingRequestRepository bookingRepo = mock(BookingRequestRepository.class);
        when(bookingRepo.save(any(BookingRequest.class))).thenAnswer(inv -> {
            BookingRequest b = inv.getArgument(0);
            if (b.getId() == null) { b.setId(ids.getAndIncrement()); bookingStore.add(b); }
            return b;
        });
        when(bookingRepo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenAnswer(inv -> new ArrayList<BookingRequest>(bookingStore));

        TenantRepository tenantRepo = mock(TenantRepository.class);
        when(tenantRepo.findById(7L)).thenReturn(Optional.of(tenant));

        http = mock(RestTemplate.class);
        service = new IntegrationService(connRepo, logRepo, mock(IntegrationRecordRepository.class),
                keyRepo, leadRepo, bookingRepo, tenantRepo,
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
    void makeWebhookSignedAndUnknownEventRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.saveConnection(tenant, null, body(
                "provider", "make",
                "config", body("webhookUrl", "https://hook.eu1.make.com/abc", "events", "nope.event"))));
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("Accepted"));
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "make",
                "config", body("webhookUrl", "https://hook.eu1.make.com/abc",
                        "events", "lead.created,payment.paid,handover.created")));
        assertTrue(String.valueOf(out.get("webhookSecretOnce")).startsWith("whsec_"));
        Map<String, Object> test = service.testConnection(tenant, (Long) out.get("id"));
        assertEquals(Boolean.TRUE, test.get("ok"));
        assertEquals("CONNECTED", conns.get(0).getStatus());
    }

    @Test
    void failedDeliveryQueuesRetryThenQueueRedeliversWithoutDuplicate() {
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "webhook", "config", body("webhookUrl", "https://example.com/hook")));
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException("down"))
                .thenReturn(ResponseEntity.ok("ok"));
        Map<String, Object> data = body("leadId", 42L, "name", "Aisha", "phone", "+60123456789");
        int delivered = service.emitEvent(tenant, "lead.created", data);
        assertEquals(0, delivered);
        IntegrationSyncLog failed = logStore.get(logStore.size() - 1);
        assertEquals("FAILED", failed.getStatus());
        assertEquals(Integer.valueOf(1), failed.getAttemptCount());
        assertTrue(failed.getNextRetryAt() != null);
        assertEquals("antcore-lead.created-42", failed.getEventId());
        // Make it due and run the queue: same eventId redelivered, attempt 2.
        failed.setNextRetryAt(java.time.Instant.now().minusSeconds(5));
        service.processRetryQueue();
        IntegrationSyncLog ok = logStore.get(logStore.size() - 1);
        assertEquals("SUCCESS", ok.getStatus());
        assertEquals(Integer.valueOf(2), ok.getAttemptCount());
        assertEquals("antcore-lead.created-42", ok.getEventId());
        // Retrying a delivered log must not send again.
        int before = logStore.size();
        Map<String, Object> again = service.retryLog(tenant, ok.getId());
        assertEquals(Boolean.TRUE, again.get("ok"));
        assertEquals(before, logStore.size());
    }

    @Test
    void metaCapiHonestConfigHashedUserDataAndTokenNotLogged() {
        Map<String, Object> out = service.saveConnection(tenant, null, body("provider", "meta_capi"));
        Map<String, Object> test = service.testConnection(tenant, (Long) out.get("id"));
        assertEquals(Boolean.FALSE, test.get("ok"));
        assertTrue(String.valueOf(test.get("message")).contains("datasetId"));
        assertNotEquals("CONNECTED", conns.get(0).getStatus());

        service.saveConnection(tenant, (Long) out.get("id"), body(
                "config", body("datasetId", "123456789012345", "testEventCode", "TEST123"),
                "secrets", body("accessToken", "EAAB-secret-token")));
        assertFalse(conns.get(0).getSecretEncrypted().contains("EAAB-secret-token"));
        final List<String> bodies = new ArrayList<String>();
        final List<String> urls = new ArrayList<String>();
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenAnswer(inv -> {
                    urls.add(inv.getArgument(0));
                    bodies.add(String.valueOf(((HttpEntity<?>) inv.getArgument(2)).getBody()));
                    return ResponseEntity.ok("{\"events_received\":1}");
                });
        Map<String, Object> data = body("leadId", 9L, "phone", "0123456789",
                "email", "Aisha@Example.com", "channel", "whatsapp",
                "click_id", "ctwa-click-1", "value", 50.0, "currency", "MYR");
        int delivered = service.emitEvent(tenant, "payment.paid", data);
        assertEquals(1, delivered);
        assertTrue(urls.get(0).contains("graph.facebook.com/v21.0/123456789012345/events"));
        String sent = bodies.get(0);
        assertTrue(sent.contains("\"event_name\":\"Purchase\""));
        assertTrue(sent.contains("\"action_source\":\"business_messaging\""));
        assertTrue(sent.contains("ctwa-click-1"));
        assertTrue(sent.contains(IntegrationService.sha256Hex("60123456789")));
        assertFalse(sent.contains("0123456789"));
        assertFalse(sent.contains("Aisha@Example.com"));
        IntegrationSyncLog log = logStore.get(logStore.size() - 1);
        assertEquals("SUCCESS", log.getStatus());
        assertFalse(String.valueOf(log.getPayloadJson()).contains("EAAB-secret-token"));
    }

    @Test
    void tiktokEventsPayloadAndRejectionIsHonest() {
        Map<String, Object> out = service.saveConnection(tenant, null, body(
                "provider", "tiktok_events",
                "config", body("pixelCode", "CABC1234567890"),
                "secrets", body("accessToken", "tt-secret")));
        when(http.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"code\":40002,\"message\":\"bad pixel\"}"));
        Map<String, Object> test = service.testConnection(tenant, (Long) out.get("id"));
        assertEquals(Boolean.FALSE, test.get("ok"));
        assertTrue(String.valueOf(test.get("message")).contains("TikTok rejected"));
        assertNotEquals("CONNECTED", conns.get(0).getStatus());
        // Payload shape: hashed phone with +, CompletePayment for payment.paid.
        Map<String, Object> payload = service.tiktokPayload(conns.get(0), "payment.paid",
                body("leadId", 3L, "phone", "0123456789", "value", 50.0, "currency", "MYR"));
        String json = service.writeJson(payload);
        assertTrue(json.contains("CompletePayment"));
        assertTrue(json.contains(IntegrationService.sha256Hex("+60123456789")));
        assertFalse(json.contains("0123456789"));
    }

    @Test
    void attributionFirstTouchAndSummaryCountsOnlyCaptured() {
        Lead lead = new Lead();
        lead.setId(11L);
        lead.setTenantId(7L);
        lead.setWaUser("60123456789");
        assertTrue(IntegrationService.applyAttribution(lead,
                body("ad_platform", "meta", "ad_id", "12001", "ctwa_clid", "click-1",
                        "utm_source", "facebook", "utm_campaign", "facial-jan")));
        // Second touch must not overwrite the first.
        IntegrationService.applyAttribution(lead, body("ad_id", "99999", "utm_campaign", "other"));
        assertEquals("12001", lead.getAdId());
        assertEquals("facial-jan", lead.getUtmCampaign());
        leadStore.add(lead);
        Lead plain = new Lead();
        plain.setId(12L);
        plain.setTenantId(7L);
        plain.setWaUser("60199999999");
        leadStore.add(plain);
        BookingRequest b = new BookingRequest();
        b.setId(21L);
        b.setTenantId(7L);
        b.setWaUser("60123456789");
        b.setLeadId(11L);
        bookingStore.add(b);
        Map<String, Object> summary = service.attributionSummary(tenant);
        assertEquals(Integer.valueOf(1), summary.get("attributedLeads"));
        assertEquals(Integer.valueOf(1), summary.get("bookings"));
        assertEquals(Integer.valueOf(0), summary.get("paidDeposits"));
    }

    @Test
    void publicBookingTeamConfirmFirstAndDeduped() {
        Map<String, Object> body = body("name", "Aisha", "phone", "+60123456789",
                "treatment", "Facial", "preferredDate", "2027-01-10", "preferredTime", "14:00",
                "utm_source", "facebook", "utm_campaign", "facial-jan", "ad_id", "12001");
        Map<String, Object> first = service.publicCreateBooking(tenant, body);
        assertEquals(Boolean.TRUE, first.get("created"));
        assertEquals("SENT_TO_RECEPTIONIST", first.get("status"));
        Map<String, Object> again = service.publicCreateBooking(tenant, body);
        assertEquals(Boolean.FALSE, again.get("created"));
        assertEquals(1, bookingStore.size());
        assertEquals(1, leadStore.size());
        assertEquals("12001", leadStore.get(0).getAdId());
        assertThrows(IllegalArgumentException.class,
                () -> service.publicCreateBooking(tenant, body("name", "No Phone")));
    }

    @Test
    void oldRowsWithNullRetryAndAttributionAreSafe() {
        IntegrationSyncLog old = new IntegrationSyncLog();
        old.setId(99L);
        old.setTenantId(7L);
        old.setStatus("FAILED");
        old.setAction("event:lead.created");
        // attemptCount/nextRetryAt/eventId all null, as on pre-P2 rows.
        logStore.add(old);
        assertEquals(null, IntegrationService.nextRetryFor(IntegrationService.MAX_ATTEMPTS));
        assertTrue(IntegrationService.nextRetryFor(1) != null);
        Map<String, Object> summary = service.attributionSummary(tenant);
        assertEquals(Integer.valueOf(0), summary.get("attributedLeads"));
        assertEquals(7, IntegrationService.EVENTS.size());
        assertTrue(IntegrationService.EVENTS.contains("payment.paid"));
        assertTrue(IntegrationService.EVENTS.contains("handover.created"));
        assertEquals(5, service.recipes().size());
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
