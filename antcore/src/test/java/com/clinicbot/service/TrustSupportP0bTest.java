package com.clinicbot.service;

import com.clinicbot.controller.CompanyController;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SupportTicket;
import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrustSupportP0bTest {

    private static CompanyChannel channel(String token, String insights, Instant syncedAt) {
        CompanyChannel row = new CompanyChannel();
        row.setPlatform("facebook");
        row.setAccountName("Secret Shop Name");
        row.setAccessToken(token);
        row.setInsightsStatus(insights);
        row.setSyncedAt(syncedAt);
        return row;
    }

    @Test
    void channelsAggregateCountsOnlyNoCustomerData() {
        Instant now = Instant.parse("2027-01-02T00:00:00Z");
        Map<String, Object> view = StatusService.channelsView(Arrays.asList(
                channel("tok-a", "ok", now.minus(1, ChronoUnit.HOURS)),
                channel("tok-b", "error", now.minus(2, ChronoUnit.HOURS)),
                channel("tok-c", "partial", now.minus(3, ChronoUnit.DAYS)),
                channel(null, "error", now)), now);
        assertEquals("channels", view.get("id"));
        assertEquals("degraded", view.get("status"));
        assertEquals(3L, view.get("connectedChannels"));
        assertEquals(2L, view.get("syncedLast24h"));
        assertEquals(2L, view.get("channelsNeedingAttention"));
        String text = String.valueOf(view);
        assertFalse(text.contains("Secret Shop"), text);
        assertFalse(text.contains("tok-"), text);
        // Empty / history-free: honest collecting, never a fake failure.
        Map<String, Object> empty = StatusService.channelsView(
                Collections.<CompanyChannel>emptyList(), now);
        assertEquals("operational", empty.get("status"));
        assertEquals(0L, empty.get("connectedChannels"));
        assertNull(empty.get("uptime30dPct"));
        // Duplicate rows count as stored; all-ok is operational.
        Map<String, Object> ok = StatusService.channelsView(Arrays.asList(
                channel("tok-a", "ok", now), channel("tok-a", "ok", now)), now);
        assertEquals("operational", ok.get("status"));
        assertEquals(2L, ok.get("connectedChannels"));
    }

    @Test
    void persistedSyncStateSurvivesReload() {
        Instant now = Instant.now();
        assertEquals("failed", CompanyController.syncState(channel("t", "error", now)));
        assertEquals("partial", CompanyController.syncState(channel("t", "partial", now)));
        assertEquals("syncing", CompanyController.syncState(channel("t", "syncing", now)));
        assertEquals("ok", CompanyController.syncState(channel("t", "ok", now)));
        assertEquals("ok", CompanyController.syncState(channel("t", null, now)));
        assertEquals("never", CompanyController.syncState(channel("t", null, null)));
        assertEquals("never", CompanyController.syncState(null));
    }

    @Test
    void ticketViewCarriesFirstResponseTarget() {
        SupportService service = new SupportService(null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        SupportTicket ticket = new SupportTicket();
        ticket.setId(9L);
        ticket.setSubject("Help");
        ticket.setStatus(SupportTicket.OPEN);
        ticket.setPriority("urgent");
        ticket.setPlan("sprout");
        ticket.setCreatedAt(Instant.now());
        ticket.setFirstResponseDueAt(Instant.now().plus(4, ChronoUnit.HOURS));
        Map<String, Object> view = service.ticketView(ticket, false, "Shop");
        assertEquals(4.0, ((Number) view.get("firstResponseTargetHours")).doubleValue(), 0.001);
        assertEquals(SupportTicket.OPEN, view.get("status"));
        assertTrue(view.get("firstResponseDueAt") != null);
    }

    @Test
    void reliabilityOwnerTierExcludesGlobalQueueAndVersionHonest() {
        SupportService service = new SupportService(null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        Map<String, Object> owner = service.reliability(tenant, false);
        // No deploy version recorded locally: null, never invented.
        assertNull(owner.get("deployVersion"));
        assertFalse(owner.containsKey("inboundQueue"));
        service.setDeployVersion("abc1234");
        assertEquals("abc1234", service.reliability(tenant, false).get("deployVersion"));
    }
}
