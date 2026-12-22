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
import com.clinicbot.service.CustomerMessageService;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IcRevealTest {

    private ConversationController controller(PortalAuthService auth, LeadRepository leads,
                                              ConversationService conversations, TelemetryService telemetry) {
        return new ConversationController(conversations, leads,
                mock(BookingRequestRepository.class), mock(PromotionRepository.class),
                mock(KnowledgeChunkRepository.class), mock(KnowledgeDocumentRepository.class),
                mock(QaCacheEntryRepository.class), mock(SubscriptionBillingService.class),
                auth, mock(WhatsAppInboundService.class), mock(KnowledgeFileStore.class), telemetry,
                mock(FacebookMessengerService.class));
    }

    @Test
    void revealReturnsIcOnlyForOwnTenantCustomerAndAudits() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("clinic-a");
        Lead lead = new Lead();
        lead.setWaUser("601111");
        lead.setIc("901231-14-5678");
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.requireTenant("Bearer x", "clinic-a")).thenReturn(tenant);
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdAndWaUser(7L, "601111")).thenReturn(Optional.of(lead));
        TelemetryService telemetry = mock(TelemetryService.class);

        Map<String, Object> out = controller(auth, leads, mock(ConversationService.class), telemetry)
                .revealIc("Bearer x", "clinic-a", "601111");

        assertEquals("901231-14-5678", out.get("ic"));
        verify(telemetry).recordEvent(org.mockito.ArgumentMatchers.eq("privacy"),
                org.mockito.ArgumentMatchers.eq("ic.reveal"),
                org.mockito.ArgumentMatchers.eq("601111"),
                org.mockito.ArgumentMatchers.contains("found=true"),
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq("clinic-a"),
                org.mockito.ArgumentMatchers.eq(200));
    }

    @Test
    void revealDoesNotLeakAnotherTenantsCustomer() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("clinic-a");
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.requireTenant("Bearer x", "clinic-a")).thenReturn(tenant);
        LeadRepository leads = mock(LeadRepository.class);
        // Customer exists under another tenant only: scoped lookup finds nothing.
        when(leads.findByTenantIdAndWaUser(7L, "601999")).thenReturn(Optional.empty());
        ConversationService conversations = mock(ConversationService.class);
        when(conversations.latestBooking(tenant, "601999")).thenReturn(null);

        Map<String, Object> out = controller(auth, leads, conversations, mock(TelemetryService.class))
                .revealIc("Bearer x", "clinic-a", "601999");

        assertNull(out.get("ic"));
    }
}
