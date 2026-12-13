package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PhoneCall;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PhoneCallRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Books a clinic slot from a spoken transcript. Uses the same free-slot calendar as WhatsApp.
 * A live phone line still has to send the transcript here; this does not place the call.
 */
@Service
public class PhoneBookingService {

    private final BookingAvailabilityService bookingAvailabilityService;
    private final BookingRequestRepository bookingRequestRepository;
    private final LeadRepository leadRepository;
    private final PhoneCallRepository phoneCallRepository;

    public PhoneBookingService(BookingAvailabilityService bookingAvailabilityService,
                               BookingRequestRepository bookingRequestRepository,
                               LeadRepository leadRepository,
                               PhoneCallRepository phoneCallRepository) {
        this.bookingAvailabilityService = bookingAvailabilityService;
        this.bookingRequestRepository = bookingRequestRepository;
        this.leadRepository = leadRepository;
        this.phoneCallRepository = phoneCallRepository;
    }

    @Transactional
    public Map<String, Object> book(Tenant tenant, String caller, String transcript) {
        String said = transcript == null ? "" : transcript.trim();
        if (said.isEmpty()) {
            throw new IllegalArgumentException("A transcript is required.");
        }
        String from = caller == null ? "" : caller.trim();
        String digits = from.replaceAll("\\D", "");
        Lead lead = digits.isEmpty() ? null : leadRepository.findByTenantIdAndWaUser(tenant.getId(), digits).orElse(null);
        String waUser = lead != null ? lead.getWaUser() : phoneKey(digits);

        PhoneCall call = new PhoneCall();
        call.setTenantId(tenant.getId());
        call.setCaller(from.isEmpty() ? waUser : clip(from, 64));
        call.setTranscript(said);

        boolean hasHint = PhoneSlots.weekday(said.toLowerCase(Locale.ROOT)) != null || PhoneSlots.clock(said) != null;
        Instant slot = hasHint ? bookingAvailabilityService.resolveSlot(tenant, said, "") : null;
        String reply;
        if (!hasHint) {
            call.setOutcome(PhoneCall.NEEDS_TIME);
            reply = "I didn't catch a day and time. Try Saturday 11am.";
        } else if (slot == null) {
            call.setOutcome(PhoneCall.NO_SLOT);
            reply = "That time is not free in the next two weeks.";
        } else {
            BookingRequest booking = new BookingRequest();
            booking.setTenantId(tenant.getId());
            booking.setWaUser(clip(waUser, 64));
            booking.setPhone(digits.isEmpty() ? null : clip(digits, 64));
            booking.setName(lead == null ? null : lead.getName());
            booking.setPreferredDate(said.length() > 64 ? said.substring(0, 64) : said);
            booking.setStatus(BookingRequest.CONFIRMED);
            booking.setSlotStart(slot);
            booking.setNotifiedVia("phone");
            booking.setSentAt(Instant.now());
            if (lead != null) {
                booking.setLeadId(lead.getId());
            }
            bookingRequestRepository.save(booking);
            call.setOutcome(PhoneCall.BOOKED);
            call.setSlotStart(slot);
            reply = bookingAvailabilityService.formatSlot(slot) + " is free. Booked.";
        }
        call.setReply(reply);
        phoneCallRepository.save(call);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("outcome", call.getOutcome());
        out.put("reply", reply);
        out.put("booked", Boolean.valueOf(PhoneCall.BOOKED.equals(call.getOutcome())));
        out.put("slotLabel", call.getSlotStart() == null ? "" : bookingAvailabilityService.formatSlot(call.getSlotStart()));
        out.put("waUser", waUser);
        return out;
    }

    private static String phoneKey(String digits) {
        String key = digits.isEmpty() ? "phone:unknown" : "phone:" + digits;
        return clip(key, 64);
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
