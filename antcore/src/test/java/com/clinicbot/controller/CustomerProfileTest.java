package com.clinicbot.controller;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.QaCacheEntryRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.FacebookMessengerService;
import com.clinicbot.service.KnowledgeFileStore;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.SubscriptionBillingService;
import com.clinicbot.service.TelemetryService;
import com.clinicbot.service.WhatsAppInboundService;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerProfileTest {

    private ConversationController controller(PortalAuthService auth, LeadRepository leads,
                                              FacebookMessengerService fb, TelemetryService telemetry) {
        return new ConversationController(mock(ConversationService.class), leads,
                mock(BookingRequestRepository.class), mock(PromotionRepository.class),
                mock(KnowledgeChunkRepository.class), mock(KnowledgeDocumentRepository.class),
                mock(QaCacheEntryRepository.class), mock(SubscriptionBillingService.class),
                auth, mock(WhatsAppInboundService.class), mock(KnowledgeFileStore.class), telemetry, fb);
    }

    @Test
    void profileMasksPsidAndLinksBusinessSuite() {
        Tenant tenant = new Tenant(); tenant.setId(7L); tenant.setCode("clinic-a");
        Lead lead = new Lead(); lead.setWaUser("1234567890123456");
        lead.setChannel("facebook"); lead.setName("Test User");
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.requireTenant("Bearer x", "clinic-a")).thenReturn(tenant);
        when(auth.canEditModelKeys("Bearer x")).thenReturn(true);
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdAndWaUser(7L, "1234567890123456")).thenReturn(Optional.of(lead));
        FacebookMessengerService fb = mock(FacebookMessengerService.class);
        when(fb.profilePicUrl(tenant, "1234567890123456")).thenReturn("https://example.com/p.jpg");
        when(fb.businessSuiteInboxUrl(tenant))
                .thenReturn("https://business.facebook.com/latest/inbox/messenger?asset_id=999");

        Map<String, Object> out = controller(auth, leads, fb, mock(TelemetryService.class))
                .customerProfile("Bearer x", "clinic-a", "1234567890123456");

        assertEquals("Messenger ID", out.get("channelIdLabel"));
        assertEquals("\u2022\u2022\u2022\u20223456", out.get("channelIdMasked"));
        assertNull(out.get("contact"));
        assertEquals(Boolean.TRUE, out.get("canCopyChannelId"));
        assertFalse(out.containsValue("1234567890123456"));
    }

    @Test
    void revealRequiresOwnerAdminAndAudits() {
        Tenant tenant = new Tenant(); tenant.setId(7L); tenant.setCode("clinic-a");
        Lead lead = new Lead(); lead.setWaUser("1234567890123456"); lead.setChannel("facebook");
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.requireChannelEditor("Bearer x", "clinic-a")).thenReturn(tenant);
        when(auth.actorLabel("Bearer x")).thenReturn("owner@example.com");
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdAndWaUser(7L, "1234567890123456")).thenReturn(Optional.of(lead));
        TelemetryService telemetry = mock(TelemetryService.class);

        Map<String, Object> out = controller(auth, leads, mock(FacebookMessengerService.class), telemetry)
                .revealChannelId("Bearer x", "clinic-a", "1234567890123456");

        assertEquals("1234567890123456", out.get("channelId"));
        verify(auth).requireChannelEditor("Bearer x", "clinic-a");
        verify(telemetry).recordEvent(org.mockito.ArgumentMatchers.eq("privacy"),
                org.mockito.ArgumentMatchers.eq("channel_id.reveal"),
                org.mockito.ArgumentMatchers.eq("\u2022\u2022\u2022\u20223456"),
                org.mockito.ArgumentMatchers.contains("found=true"),
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq("clinic-a"),
                org.mockito.ArgumentMatchers.eq(200));
    }
}
