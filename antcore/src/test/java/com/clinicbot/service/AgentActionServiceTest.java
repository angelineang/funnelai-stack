package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.PendingAction;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PendingActionRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AgentActionServiceTest {

    @Test
    public void confirmWordsAcrossLanguages() {
        assertTrue(AgentActionService.isConfirm("YES"));
        assertTrue(AgentActionService.isConfirm("ya boleh"));
        assertTrue(AgentActionService.isConfirm("Confirm please"));
        assertTrue(AgentActionService.isConfirm("\u786e\u8ba4"));
        assertFalse(AgentActionService.isConfirm("maybe tomorrow"));
        assertFalse(AgentActionService.isConfirm("yes but change the time please ok"));
    }

    @Test
    public void declineWords() {
        assertTrue(AgentActionService.isDecline("No"));
        assertTrue(AgentActionService.isDecline("cancel"));
        assertTrue(AgentActionService.isDecline("\u53d6\u6d88"));
        assertFalse(AgentActionService.isDecline("not yet, what time?"));
    }

    /**
     * Antcore is not integrated with the real booking system: a customer YES
     * must only create a request pending team confirmation — never a
     * CONFIRMED booking, never a BOOKED lead, never a promised slot.
     */
    @Test
    public void yesCreatesPendingTeamRequestNeverAutoConfirms() {
        PendingAction pending = new PendingAction();
        pending.setTenantId(7L);
        pending.setWaUser("601111");
        pending.setStatus(PendingAction.STATUS_PENDING);
        pending.setExpiresAt(Instant.now().plus(30, ChronoUnit.MINUTES));

        List<Object> savedBookings = new ArrayList<Object>();
        PendingActionRepository pendingRepo = (PendingActionRepository) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{PendingActionRepository.class},
                (proxy, method, args) -> {
                    if ("findFirstByTenantIdAndWaUserAndStatusOrderByIdDesc".equals(method.getName())) {
                        return Optional.of(pending);
                    }
                    if ("save".equals(method.getName())) {
                        return args[0];
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        BookingRequestRepository bookingRepo = (BookingRequestRepository) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{BookingRequestRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        savedBookings.add(args[0]);
                        return args[0];
                    }
                    if ("findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc".equals(method.getName())) {
                        return new ArrayList<Object>();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        LeadRepository leadRepo = (LeadRepository) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{LeadRepository.class},
                (proxy, method, args) -> {
                    if ("save".equals(method.getName())) {
                        return args[0];
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        FunnelTrackingService funnel = new FunnelTrackingService(null, null) {
            @Override
            public void trackBooking(Tenant tenant, String waUser, String treatment, String locale) {
            }
        };
        AgentActionService service = new AgentActionService(
                pendingRepo, bookingRepo, leadRepo, funnel, new AppProperties());

        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setLocale("en");
        Lead lead = new Lead();
        lead.setTenantId(7L);
        lead.setWaUser("601111");
        lead.setPreferredDay("Monday");
        lead.setPreferredTime("3pm");
        lead.setStatus(LeadStatus.INTERESTED);

        AgentActionService.Outcome outcome = service.handleConfirmation(tenant, lead, "YES", "en");

        assertTrue(outcome.requestCreated);
        assertEquals(1, savedBookings.size());
        BookingRequest booking = (BookingRequest) savedBookings.get(0);
        assertEquals(BookingRequest.SENT_TO_RECEPTIONIST, booking.getStatus());
        assertNotEquals(BookingRequest.CONFIRMED, booking.getStatus());
        assertNull(booking.getSlotStart());
        assertEquals(LeadStatus.BOOKING_REQUESTED, lead.getStatus());
        assertNotEquals(LeadStatus.BOOKED, lead.getStatus());
        assertEquals(PendingAction.STATUS_REQUEST_SENT, pending.getStatus());
        String reply = outcome.reply.toLowerCase();
        assertTrue(reply.contains("not confirmed yet"));
        assertTrue(reply.contains("team will confirm"));
        assertFalse(reply.contains("is available"));
        assertFalse(reply.contains("appointment is confirmed"));
    }

    @Test
    public void proposalWordingNeverPromisesAvailability() {
        for (String locale : new String[]{"en", "ms", "zh"}) {
            String proposal = AgentActionService.proposalMessage(locale, "Monday 3pm");
            String received = AgentActionService.requestReceivedMessage(locale, "Monday 3pm");
            assertFalse(proposal.toLowerCase().contains("is available"), locale);
            assertFalse(received.toLowerCase().contains("is available"), locale);
        }
        assertTrue(AgentActionService.proposalMessage("en", "Monday 3pm")
                .contains("not confirmed yet"));
        assertTrue(AgentActionService.requestReceivedMessage("ms", "Isnin 3pm")
                .contains("belum disahkan"));
    }
}
