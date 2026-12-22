package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BookingDedupeTest {

    private BookingRequest row(long id, String wa, String treatment, String status,
                               String date, long createdOffsetSec) {
        BookingRequest b = new BookingRequest();
        b.setId(id);
        b.setTenantId(7L);
        b.setWaUser(wa);
        b.setName("Test Person");
        b.setTreatment(treatment);
        b.setStatus(status);
        b.setPreferredDate(date);
        b.setCreatedAt(Instant.parse("2026-12-20T00:00:00Z").plusSeconds(createdOffsetSec));
        return b;
    }

    private ConversationService service(List<BookingRequest> rows) {
        BookingRequestRepository repo = (BookingRequestRepository) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{BookingRequestRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        return args[0];
                    }
                    if ("findByTenantIdAndStatusInOrderByCreatedAtAsc".equals(method.getName())) {
                        List<BookingRequest> out = new ArrayList<BookingRequest>();
                        for (BookingRequest r : rows) {
                            if (ConversationService.OPEN_BOOKING_STATUSES.contains(r.getStatus())) {
                                out.add(r);
                            }
                        }
                        return out;
                    }
                    if ("findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc".equals(method.getName())) {
                        List<BookingRequest> out = new ArrayList<BookingRequest>();
                        for (BookingRequest r : rows) {
                            if (r.getWaUser().equals(args[1])
                                    && ConversationService.OPEN_BOOKING_STATUSES.contains(r.getStatus())) {
                                out.add(0, r);
                            }
                        }
                        return out;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return new ConversationService(null, repo, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("demo");
        return t;
    }

    @Test
    public void duplicateWaitingRowsMergeIntoOneKeeper() {
        List<BookingRequest> rows = new ArrayList<BookingRequest>(Arrays.asList(
                row(1, "psid-a", "Femitone Chair", BookingRequest.SENT_TO_RECEPTIONIST, null, 0),
                row(2, "psid-a", "Femitone Chair", BookingRequest.SENT_TO_RECEPTIONIST, null, 60),
                row(3, "psid-a", " femitone  chair ", BookingRequest.SENT_TO_RECEPTIONIST, "Saturday", 120),
                row(4, "psid-b", "Femitone Chair", BookingRequest.SENT_TO_RECEPTIONIST, null, 0),
                row(5, "psid-a", "Hydrafacial", BookingRequest.SENT_TO_RECEPTIONIST, null, 0)));
        ConversationService svc = service(rows);
        int merged = svc.dedupeOpenBookings(tenant());
        assertEquals(2, merged);
        long waitingA = 0;
        for (BookingRequest r : rows) {
            if ("psid-a".equals(r.getWaUser())
                    && ConversationService.normalizeTreatment(r.getTreatment()).equals("femitone chair")
                    && BookingRequest.SENT_TO_RECEPTIONIST.equals(r.getStatus())) {
                waitingA++;
                // Keeper carries the merged preference.
                assertEquals("Saturday", r.getPreferredDate());
            }
            if (BookingRequest.SUPERSEDED.equals(r.getStatus())) {
                assertNotNull(r.getSupersededAt());
                assertNotNull(r.getSupersededById());
            }
        }
        assertEquals(1, waitingA);
        // Other lead and other treatment untouched.
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, rows.get(3).getStatus());
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, rows.get(4).getStatus());
        // Idempotent second run.
        assertEquals(0, svc.dedupeOpenBookings(tenant()));
    }

    @Test
    public void blankTreatmentRowMergesIntoNamedGroup() {
        List<BookingRequest> rows = new ArrayList<BookingRequest>(Arrays.asList(
                row(1, "psid-a", null, BookingRequest.COLLECTING, null, 0),
                row(2, "psid-a", "Hydrafacial", BookingRequest.SENT_TO_RECEPTIONIST, "Sunday", 60)));
        assertEquals(1, service(rows).dedupeOpenBookings(tenant()));
        assertEquals(BookingRequest.SUPERSEDED, rows.get(0).getStatus());
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, rows.get(1).getStatus());
    }

    @Test
    public void findOpenBookingMatchesTreatmentOrBlank() {
        BookingRequest named = row(1, "psid-a", "Hydrafacial",
                BookingRequest.SENT_TO_RECEPTIONIST, null, 0);
        BookingRequest blank = row(2, "psid-a", null,
                BookingRequest.COLLECTING, null, 60);
        ConversationService svc = service(new ArrayList<BookingRequest>(
                Arrays.asList(named, blank)));
        assertSame(named, svc.findOpenBooking(tenant(), "psid-a", "hydrafacial"));
        assertSame(blank, svc.findOpenBooking(tenant(), "psid-a", "Botox"));
        assertTrue(svc.findOpenBooking(tenant(), "psid-a", null) != null);
    }
}
