package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Dashboard "Requested a booking" must match the CRM waiting list. */
class CompanyControllerDashboardBookingTest {

    @Test
    @SuppressWarnings("unchecked")
    void bookingCountAndRowsAreWaitingCrmRequestsNotFunnelEvents() {
        PortalAuthService auth = mock(PortalAuthService.class);
        LeadRepository leads = mock(LeadRepository.class);
        FunnelTrackingService funnel = mock(FunnelTrackingService.class);
        ConversationService conversation = mock(ConversationService.class);
        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        FunnelEventRepository events = mock(FunnelEventRepository.class);

        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setLocale("en");
        when(auth.requireTenant("Bearer x", "demo")).thenReturn(tenant);
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Collections.emptyList());

        Map<String, Long> counts = new LinkedHashMap<String, Long>();
        counts.put("BOOKING", 99L);
        counts.put("CONVERTED", 0L);
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("counts", counts);
        summary.put("labels", Collections.emptyMap());
        when(funnel.summary(7L, "en")).thenReturn(summary);

        when(bookings.findByTenantIdOrderByCreatedAtDesc(7L)).thenReturn(Arrays.asList(
                booking(3L, "skin booster", "Wednesday (2026-12-27)", "2pm", BookingRequest.SENT_TO_RECEPTIONIST),
                booking(2L, "hydrafacial", "tomorrow (2026-12-12)", null, BookingRequest.COLLECTING),
                booking(1L, "hydrafacial", "2026-12-06 14:30", null, BookingRequest.CONFIRMED),
                booking(0L, "facial", "2026-12-01", null, BookingRequest.REJECTED)));
        when(events.findByTenantIdOrderByCreatedAtDesc(7L)).thenReturn(Collections.emptyList());

        CompanyController controller = new CompanyController(auth, mock(TenantService.class), leads,
                mock(ChatLogRepository.class), funnel, conversation, mock(SocialPostRepository.class),
                events, mock(CompanyChannelRepository.class), mock(GoogleSearchConsoleService.class),
                mock(WhatsAppInboundService.class), bookings, mock(LoyaltyStampRepository.class),
                mock(VideoJobRepository.class));

        Map<String, Object> out = controller.dashboard("Bearer x", "demo");

        verify(conversation).ensureListedBookings(tenant);
        assertEquals(2L, out.get("bookingWaitingCount"));
        Map<String, Object> funnelOut = (Map<String, Object>) out.get("funnel");
        assertEquals(2L, ((Map<String, Long>) funnelOut.get("counts")).get("BOOKING"));

        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("bookingRequests");
        assertEquals(2, rows.size());
        assertEquals("skin booster", rows.get(0).get("treatment"));
        assertEquals("Wednesday (2026-12-27)", rows.get(0).get("preferredDate"));
        assertEquals("2pm", rows.get(0).get("preferredTime"));
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, rows.get(0).get("status"));
        assertEquals("BOOKING", rows.get(0).get("step"));

        List<Map<String, Object>> people = (List<Map<String, Object>>) out.get("funnelPeople");
        assertEquals(2, people.size());
        assertEquals("skin booster", people.get(0).get("treatment"));
    }

    private static BookingRequest booking(Long id, String treatment, String date, String time, String status) {
        BookingRequest booking = new BookingRequest();
        booking.setId(id);
        booking.setTenantId(7L);
        booking.setWaUser("wa-" + id);
        booking.setName("Customer " + id);
        booking.setTreatment(treatment);
        booking.setPreferredDate(date);
        booking.setPreferredTime(time);
        booking.setStatus(status);
        return booking;
    }
}
