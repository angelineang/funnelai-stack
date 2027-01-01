package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerCart;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.RecoverySend;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerCartRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.RecoverySendRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RecoveryAutomationServiceTest {

    private final TenantRepository tenantRepo = mock(TenantRepository.class);
    private final LeadRepository leadRepo = mock(LeadRepository.class);
    private final BookingRequestRepository bookingRepo = mock(BookingRequestRepository.class);
    private final CustomerCartRepository cartRepo = mock(CustomerCartRepository.class);
    private final RecoverySendRepository recoveryRepo = mock(RecoverySendRepository.class);
    private final WaTemplateRepository templateRepo = mock(WaTemplateRepository.class);
    private final MetaWhatsAppService meta = mock(MetaWhatsAppService.class);
    private final RecoveryAutomationService recovery = new RecoveryAutomationService(
            tenantRepo, leadRepo, bookingRepo, cartRepo, recoveryRepo, templateRepo, meta);

    private final Instant now = Instant.parse("2027-01-02T04:00:00Z");
    private final List<RecoverySend> saved = new ArrayList<RecoverySend>();

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L); t.setCode("demo"); t.setName("Demo Clinic");
        t.setWhatsappFrom("60120000000"); t.setMetaPhoneNumberId("123456");
        t.setLocale("en");
        return t;
    }

    private Lead lead(long id, Boolean optIn, Instant lastMessage) {
        Lead lead = new Lead();
        lead.setId(id); lead.setTenantId(7L);
        lead.setWaUser("6012111111" + id); lead.setName("Customer " + id);
        lead.setStatus(LeadStatus.ENGAGED); lead.setWaOptIn(optIn);
        lead.setLastMessageAt(lastMessage);
        return lead;
    }

    private BookingRequest booking(long id, long leadId, String status, Instant slot) {
        BookingRequest b = new BookingRequest();
        b.setId(id); b.setTenantId(7L); b.setLeadId(leadId);
        b.setWaUser("6012111111" + leadId); b.setStatus(status);
        b.setSlotStart(slot); b.setSlotEnd(slot.plus(1, ChronoUnit.HOURS));
        b.setCreatedAt(slot.minus(2, ChronoUnit.DAYS));
        b.setTreatment("Facial");
        return b;
    }

    private WaTemplate template(String name, String status) {
        WaTemplate t = new WaTemplate();
        t.setTenantId(7L); t.setName(name); t.setLanguage("en");
        t.setCategory("UTILITY"); t.setStatus(status);
        t.setBodyText("Hi {{1}}, {{2}} {{3}}");
        return t;
    }

    private void wire(List<Lead> leads, List<BookingRequest> bookings,
                      List<CustomerCart> carts, List<WaTemplate> templates) {
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(leads);
        when(bookingRepo.findByTenantIdOrderByCreatedAtDesc(7L)).thenReturn(bookings);
        when(cartRepo.findByTenantIdOrderByUpdatedAtDesc(7L)).thenReturn(carts);
        when(templateRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(templates);
        when(recoveryRepo.findByTenantIdAndKindAndSourceKey(anyLong(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(recoveryRepo.findByTenantIdOrderByCreatedAtDesc(7L)).thenReturn(saved);
        when(recoveryRepo.save(any(RecoverySend.class))).thenAnswer(inv -> {
            RecoverySend row = inv.getArgument(0);
            if (!saved.contains(row)) saved.add(row);
            return row;
        });
    }

    @Test
    void oldTenantRowDefaultsDisabledWithSensibleDelayCapTemplate() {
        Tenant t = tenant(); // all recovery columns null, as on old DB rows
        wire(Collections.<Lead>emptyList(), Collections.<BookingRequest>emptyList(),
                Collections.<CustomerCart>emptyList(), Collections.<WaTemplate>emptyList());
        Map<String, Object> view = recovery.view(t);
        @SuppressWarnings("unchecked")
        Map<String, Object> noShow = (Map<String, Object>) view.get("no_show");
        assertEquals(Boolean.FALSE, noShow.get("enabled"));
        assertEquals(2, noShow.get("delayHours"));
        assertEquals(50, noShow.get("dailyCap"));
        assertEquals("no_show_recovery", noShow.get("templateName"));
        assertTrue(!RecoveryAutomationService.anyEnabled(t));
    }

    @Test
    void noShowOutside24hSendsApprovedTemplateOnceClaimed() {
        Tenant t = tenant(); t.setRecoveryNoShowEnabled(Boolean.TRUE);
        Lead lead = lead(1L, Boolean.TRUE, now.minus(3, ChronoUnit.DAYS));
        BookingRequest noShow = booking(10L, 1L, BookingRequest.NO_SHOW,
                now.minus(5, ChronoUnit.HOURS));
        wire(Arrays.asList(lead), Arrays.asList(noShow),
                Collections.<CustomerCart>emptyList(),
                Arrays.asList(template("no_show_recovery", WaTemplate.APPROVED)));

        Map<String, Object> out = recovery.run(t, now);

        assertEquals(1, out.get("sent"));
        verify(meta).sendTemplate(eq("123456"), eq("60121111111"),
                eq("no_show_recovery"), eq("en"), any());
        assertEquals(1, saved.size());
        assertEquals(RecoverySend.SENT, saved.get(0).getStatus());
        assertEquals("booking:10", saved.get(0).getSourceKey());
    }

    @Test
    void noShowInside24hSendsFreeTextWithoutTemplate() {
        Tenant t = tenant(); t.setRecoveryNoShowEnabled(Boolean.TRUE);
        // Replied before the appointment, silent since: inside 24h window.
        Lead lead = lead(1L, Boolean.TRUE, now.minus(6, ChronoUnit.HOURS));
        BookingRequest noShow = booking(10L, 1L, BookingRequest.NO_SHOW,
                now.minus(5, ChronoUnit.HOURS));
        wire(Arrays.asList(lead), Arrays.asList(noShow),
                Collections.<CustomerCart>emptyList(),
                Collections.<WaTemplate>emptyList());

        Map<String, Object> out = recovery.run(t, now);

        assertEquals(1, out.get("sent"));
        verify(meta).sendText(eq("123456"), eq("60121111111"), anyString());
        assertEquals("FREE_TEXT", saved.get(0).getChannel());
    }

    @Test
    void outside24hWithoutApprovedTemplateIsBlockedNotFreeText() {
        Tenant t = tenant(); t.setRecoveryReviewEnabled(Boolean.TRUE);
        Lead lead = lead(1L, Boolean.TRUE, now.minus(4, ChronoUnit.DAYS));
        BookingRequest done = booking(11L, 1L, BookingRequest.COMPLETED,
                now.minus(2, ChronoUnit.DAYS));
        wire(Arrays.asList(lead), Arrays.asList(done),
                Collections.<CustomerCart>emptyList(),
                Arrays.asList(template("review_request", WaTemplate.PENDING)));

        Map<String, Object> out = recovery.run(t, now);

        assertEquals(0, out.get("sent"));
        assertEquals(1, out.get("blockedTemplate"));
        verify(meta, never()).sendText(anyString(), anyString(), anyString());
        verify(meta, never()).sendTemplate(anyString(), anyString(), anyString(),
                anyString(), any());
        assertTrue(String.valueOf(out.get("error")).contains("not approved"));
        assertEquals(0, saved.size()); // no terminal row: retries after approval
    }

    @Test
    void repliedBookedOptOutAndCompletedAllStop() {
        Tenant t = tenant(); t.setRecoveryNoShowEnabled(Boolean.TRUE);
        Instant slot = now.minus(5, ChronoUnit.HOURS);
        Lead replied = lead(1L, Boolean.TRUE, now.minus(1, ChronoUnit.HOURS));
        Lead booked = lead(2L, Boolean.TRUE, now.minus(3, ChronoUnit.DAYS));
        Lead optedOut = lead(3L, Boolean.FALSE, now.minus(3, ChronoUnit.DAYS));
        Lead completed = lead(4L, Boolean.TRUE, now.minus(3, ChronoUnit.DAYS));
        BookingRequest rebooked = booking(21L, 2L, BookingRequest.CONFIRMED,
                now.plus(1, ChronoUnit.DAYS));
        rebooked.setCreatedAt(now.minus(2, ChronoUnit.HOURS));
        BookingRequest doneLater = booking(22L, 4L, BookingRequest.COMPLETED,
                now.minus(1, ChronoUnit.HOURS));
        doneLater.setCreatedAt(now.minus(2, ChronoUnit.HOURS));
        wire(Arrays.asList(replied, booked, optedOut, completed),
                Arrays.asList(booking(10L, 1L, BookingRequest.NO_SHOW, slot),
                        booking(11L, 2L, BookingRequest.NO_SHOW, slot),
                        booking(12L, 3L, BookingRequest.NO_SHOW, slot),
                        booking(13L, 4L, BookingRequest.NO_SHOW, slot),
                        rebooked, doneLater),
                Collections.<CustomerCart>emptyList(),
                Arrays.asList(template("no_show_recovery", WaTemplate.APPROVED)));

        Map<String, Object> out = recovery.run(t, now);

        assertEquals(0, out.get("sent"));
        assertEquals(4, out.get("stopped"));
        List<String> statuses = new ArrayList<String>();
        for (RecoverySend row : saved) statuses.add(row.getStatus());
        assertTrue(statuses.contains("STOPPED_REPLIED"));
        assertTrue(statuses.contains("STOPPED_BOOKED"));
        assertTrue(statuses.contains("STOPPED_OPT_OUT"));
        assertTrue(statuses.contains("STOPPED_COMPLETED"));
    }

    @Test
    void abandonedEnquiryAndCatalogCartHookShareOneKind() {
        Tenant t = tenant(); t.setRecoveryAbandonedEnabled(Boolean.TRUE);
        Lead enquirer = lead(1L, Boolean.TRUE, now.minus(2, ChronoUnit.DAYS));
        enquirer.setInterestTreatment("Laser");
        Lead shopper = lead(2L, Boolean.TRUE, now.minus(2, ChronoUnit.DAYS));
        CustomerCart cart = new CustomerCart();
        cart.setId(9L); cart.setTenantId(7L); cart.setLeadId(2L);
        cart.setWaUser(shopper.getWaUser()); cart.setStatus(CustomerCart.ABANDONED);
        cart.setRecoveryHookAt(now.minus(1, ChronoUnit.HOURS));
        wire(Arrays.asList(enquirer, shopper),
                Collections.<BookingRequest>emptyList(),
                Arrays.asList(cart),
                Arrays.asList(template("abandoned_enquiry", WaTemplate.APPROVED)));

        Map<String, Object> out = recovery.run(t, now);

        // One message each; the shopper is not also nudged as an enquiry.
        assertEquals(2, out.get("sent"));
        List<String> keys = new ArrayList<String>();
        for (RecoverySend row : saved) keys.add(row.getSourceKey());
        assertTrue(keys.contains("cart:9"));
        assertTrue(keys.stream().anyMatch(k -> k.startsWith("lead:1:")));
    }

    @Test
    void dailyCapDefersExcessAndExistingSentRowIsIdempotent() {
        Tenant t = tenant();
        t.setRecoveryAbandonedEnabled(Boolean.TRUE);
        t.setRecoveryAbandonedDailyCap(1);
        Lead a = lead(1L, Boolean.TRUE, now.minus(2, ChronoUnit.DAYS));
        Lead b = lead(2L, Boolean.TRUE, now.minus(2, ChronoUnit.DAYS));
        wire(Arrays.asList(a, b), Collections.<BookingRequest>emptyList(),
                Collections.<CustomerCart>emptyList(),
                Arrays.asList(template("abandoned_enquiry", WaTemplate.APPROVED)));

        Map<String, Object> out = recovery.run(t, now);
        assertEquals(1, out.get("sent"));
        assertEquals(1, out.get("capped"));

        // Second run: the sent episode is already claimed, never resent.
        RecoverySend sentRow = saved.get(0);
        when(recoveryRepo.findByTenantIdAndKindAndSourceKey(
                eq(7L), eq("abandoned"), eq(sentRow.getSourceKey())))
                .thenReturn(Optional.of(sentRow));
        when(recoveryRepo.countByTenantIdAndKindAndStatusAndSentAtGreaterThanEqual(
                eq(7L), eq("abandoned"), eq(RecoverySend.SENT), any(Instant.class)))
                .thenReturn(1L);
        Map<String, Object> again = recovery.run(t, now.plus(1, ChronoUnit.HOURS));
        assertEquals(0, again.get("sent")); // claimed row skipped, other lead still capped
        assertEquals(1, again.get("capped"));
        verify(meta, org.mockito.Mockito.times(1))
                .sendTemplate(anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void unknownOptInSkippedAndDelayAndLookbackRespected() {
        Tenant t = tenant(); t.setRecoveryAbandonedEnabled(Boolean.TRUE);
        Lead unknown = lead(1L, null, now.minus(2, ChronoUnit.DAYS));
        Lead tooRecent = lead(2L, Boolean.TRUE, now.minus(2, ChronoUnit.HOURS));
        Lead tooOld = lead(3L, Boolean.TRUE, now.minus(30, ChronoUnit.DAYS));
        wire(Arrays.asList(unknown, tooRecent, tooOld),
                Collections.<BookingRequest>emptyList(),
                Collections.<CustomerCart>emptyList(),
                Arrays.asList(template("abandoned_enquiry", WaTemplate.APPROVED)));

        Map<String, Object> out = recovery.run(t, now);
        assertEquals(0, out.get("sent"));
        assertEquals(1, out.get("skipped"));
        assertEquals(0, saved.size());
    }

    @Test
    void settingsClampAndReviewUrlValidated() {
        Tenant t = tenant();
        wire(Collections.<Lead>emptyList(), Collections.<BookingRequest>emptyList(),
                Collections.<CustomerCart>emptyList(), Collections.<WaTemplate>emptyList());
        Map<String, Object> body = new HashMap<String, Object>();
        Map<String, Object> review = new HashMap<String, Object>();
        review.put("enabled", Boolean.TRUE);
        review.put("delayHours", 99999);
        review.put("dailyCap", 0);
        body.put("review", review);
        body.put("reviewUrl", "https://g.page/r/example/review");
        recovery.updateSettings(t, body);
        assertEquals(Boolean.TRUE, t.getRecoveryReviewEnabled());
        assertEquals(Integer.valueOf(720), t.getRecoveryReviewDelayHours());
        assertEquals(Integer.valueOf(1), t.getRecoveryReviewDailyCap());
        assertEquals("https://g.page/r/example/review", t.getRecoveryReviewUrl());
    }

    @Test
    void freeTextLocalisedEnMsZh() {
        Tenant t = tenant();
        Lead lead = lead(1L, Boolean.TRUE, now);
        RecoveryAutomationService.Candidate c = new RecoveryAutomationService.Candidate();
        t.setLocale("en");
        assertTrue(RecoveryAutomationService.freeText(t, "review", lead, c)
                .contains("thank you for visiting"));
        t.setLocale("ms");
        assertTrue(RecoveryAutomationService.freeText(t, "review", lead, c)
                .contains("terima kasih"));
        t.setLocale("zh");
        assertTrue(RecoveryAutomationService.freeText(t, "review", lead, c)
                .contains("感谢您光临"));
    }
}
