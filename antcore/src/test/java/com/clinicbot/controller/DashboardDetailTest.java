package com.clinicbot.controller;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.VideoJobRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.FunnelTrackingService;
import com.clinicbot.service.GoogleSearchConsoleService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.TenantService;
import com.clinicbot.service.WhatsAppInboundService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Dashboard number-card detail rows: masked contact, no IC, honest revenue. */
class DashboardDetailTest {

    private CompanyController controller(LeadRepository leads) {
        PortalAuthService auth = mock(PortalAuthService.class);
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        when(auth.requireTenant("Bearer x", "demo")).thenReturn(tenant);
        return new CompanyController(auth, mock(TenantService.class), leads,
                mock(ChatLogRepository.class), mock(FunnelTrackingService.class),
                mock(ConversationService.class), mock(SocialPostRepository.class),
                mock(FunnelEventRepository.class), mock(CompanyChannelRepository.class),
                mock(GoogleSearchConsoleService.class), mock(WhatsAppInboundService.class),
                mock(BookingRequestRepository.class), mock(LoyaltyStampRepository.class),
                mock(VideoJobRepository.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void leadsDetailMasksMessengerIdAndOmitsIc() {
        Lead fb = new Lead();
        fb.setId(1L);
        fb.setTenantId(7L);
        fb.setWaUser("1234567890123456");
        fb.setChannel("facebook");
        fb.setIc("900101-14-1234");
        Lead wa = new Lead();
        wa.setId(2L);
        wa.setTenantId(7L);
        wa.setWaUser("60123456789");
        wa.setChannel("whatsapp");
        wa.setName("Mei");
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Arrays.asList(fb, wa));

        Map<String, Object> out = controller(leads).dashboardDetail("Bearer x", "demo", "leads");

        assertEquals(2L, out.get("total"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("rows");
        assertEquals(2, rows.size());
        for (Map<String, Object> row : rows) {
            assertFalse(row.containsKey("ic"), "IC must never be in dashboard detail rows");
        }
        Object contact = rows.get(0).get("contact");
        assertTrue(contact == null || !String.valueOf(contact).contains("1234567890123456"),
                "raw PSID must not be shown as contact");
        assertTrue(String.valueOf(rows.get(0).get("channelIdMasked")).contains("3456"));
    }

    @Test
    void revenueDetailIsHonestEmpty() {
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Collections.emptyList());
        Map<String, Object> out = controller(leads).dashboardDetail("Bearer x", "demo", "revenue");
        assertEquals(0L, out.get("total"));
        assertTrue(String.valueOf(out.get("note")).contains("No revenue is stored"));
    }
}
