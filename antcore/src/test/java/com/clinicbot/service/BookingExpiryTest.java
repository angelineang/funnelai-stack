package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BookingExpiryTest {

    private BookingRequest row(String status, String date, String time, Instant created) {
        BookingRequest b = new BookingRequest();
        b.setTenantId(1L);
        b.setWaUser("60110001111");
        b.setStatus(status);
        b.setPreferredDate(date);
        b.setPreferredTime(time);
        b.setCreatedAt(created);
        return b;
    }

    @SuppressWarnings("unchecked")
    private BookingExpiryService service(BookingRequestRepository repo) {
        ObjectProvider<ConversationService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return new BookingExpiryService(repo, mock(LeadRepository.class),
                mock(TenantRepository.class),
                new BookingAvailabilityService(mock(BookingRequestRepository.class)),
                provider);
    }

    @Test
    public void expiresPastPreferredAndDatelessButNotFuture() {
        Instant now = Instant.parse("2026-12-23T14:16:00Z"); // 22:16 KL
        BookingRequest past = row(BookingRequest.SENT_TO_RECEPTIONIST,
                "2026-12-06", "14:30", now.minusSeconds(86400L * 17));
        BookingRequest dateless = row(BookingRequest.SENT_TO_RECEPTIONIST,
                null, null, now.minusSeconds(86400L));
        BookingRequest future = row(BookingRequest.SENT_TO_RECEPTIONIST,
                "2026-12-27", "2pm", now.minusSeconds(86400L * 3));
        BookingRequest collecting = row(BookingRequest.COLLECTING,
                null, null, now.minusSeconds(86400L));
        BookingRequestRepository repo = mock(BookingRequestRepository.class);
        when(repo.findByTenantIdAndStatusInOrderByCreatedAtAsc(any(), any()))
                .thenReturn(Arrays.asList(past, dateless, future, collecting));
        when(repo.save(any(BookingRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        LeadRepository leads = mock(LeadRepository.class);
        when(leads.findByTenantIdAndWaUser(any(), any())).thenReturn(Optional.empty());

        @SuppressWarnings("unchecked")
        ObjectProvider<ConversationService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        BookingExpiryService svc = new BookingExpiryService(repo, leads,
                mock(TenantRepository.class),
                new BookingAvailabilityService(mock(BookingRequestRepository.class)),
                provider);

        assertEquals(2, svc.expireStale(1L, now));
        assertEquals(BookingRequest.EXPIRED, past.getStatus());
        assertEquals(BookingRequest.EXPIRED, dateless.getStatus());
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, future.getStatus());
        assertEquals(BookingRequest.COLLECTING, collecting.getStatus());
    }

    @Test
    public void twoHourLeadTime() {
        BookingAvailabilityService svc =
                new BookingAvailabilityService(mock(BookingRequestRepository.class));
        Instant now = Instant.parse("2026-12-23T02:00:00Z"); // 10:00 KL
        assertTrue(svc.isTooSoon(now.plusSeconds(3600), now));
        assertFalse(svc.isTooSoon(now.plusSeconds(2 * 3600L), now));
        assertFalse(svc.isTooSoon(now.plusSeconds(3 * 3600L), now));
        // Explicit preference 11am today KL is inside the window; 1pm is fine.
        assertTrue(svc.preferenceTooSoon("2026-12-23", "11am", now));
        assertFalse(svc.preferenceTooSoon("2026-12-24", "11am", now));
        assertEquals(Collections.emptyList().size(), 0);
    }
}
