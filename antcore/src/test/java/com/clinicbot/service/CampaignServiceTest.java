package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaCampaign;
import com.clinicbot.domain.WaCampaignRecipient;
import com.clinicbot.domain.WaOptInRecord;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRecipientRepository;
import com.clinicbot.repository.WaCampaignRepository;
import com.clinicbot.repository.WaOptInRecordRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class CampaignServiceTest {

    private final WaCampaignRepository campaignRepo = mock(WaCampaignRepository.class);
    private final WaCampaignRecipientRepository recipientRepo = mock(WaCampaignRecipientRepository.class);
    private final WaTemplateRepository templateRepo = mock(WaTemplateRepository.class);
    private final LeadRepository leadRepo = mock(LeadRepository.class);
    private final PromotionRepository promotionRepo = mock(PromotionRepository.class);
    private final TenantRepository tenantRepo = mock(TenantRepository.class);
    private final BookingRequestRepository bookingRepo = mock(BookingRequestRepository.class);
    private final LoyaltyCardRepository loyaltyRepo = mock(LoyaltyCardRepository.class);
    private final WaOptInRecordRepository optInRepo = mock(WaOptInRecordRepository.class);
    private final MetaWhatsAppService meta = mock(MetaWhatsAppService.class);
    private final CampaignService campaigns = new CampaignService(campaignRepo, recipientRepo,
            templateRepo, leadRepo, promotionRepo, tenantRepo, bookingRepo, loyaltyRepo, optInRepo, meta);

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("demo");
        t.setName("Demo");
        t.setWhatsappFrom("60120000000");
        t.setMetaPhoneNumberId("123456");
        return t;
    }

    private Lead lead(long id, String waUser, Boolean optIn) {
        Lead lead = new Lead();
        lead.setId(id);
        lead.setTenantId(7L);
        lead.setWaUser(waUser);
        lead.setName("Customer " + id);
        lead.setStatus(LeadStatus.ENGAGED);
        lead.setWaOptIn(optIn);
        return lead;
    }

    private WaTemplate template(String status) {
        WaTemplate template = new WaTemplate();
        template.setId(3L);
        template.setTenantId(7L);
        template.setName("promo_august");
        template.setLanguage("en");
        template.setCategory("MARKETING");
        template.setStatus(status);
        template.setBodyText("Hi {{1}}, {{2}} is on now.");
        return template;
    }

    @Test
    void audienceExcludesOptOutUnknownNoPhoneAndDuplicates() {
        Lead ok = lead(1L, "60121111111", Boolean.TRUE);
        Lead optedOut = lead(2L, "60122222222", Boolean.FALSE);
        Lead unknown = lead(3L, "60123333333", null);
        Lead fbLead = lead(4L, "fb-lead:999", Boolean.TRUE);
        Lead duplicate = lead(5L, "60121111111", Boolean.TRUE);
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Arrays.asList(ok, optedOut, unknown, fbLead, duplicate));

        CampaignService.Audience audience = campaigns.resolveAudience(tenant(), new HashMap<String, Object>());

        assertEquals(5, audience.matched);
        assertEquals(1, audience.eligible.size());
        assertEquals(1, audience.excludedOptOut);
        assertEquals(1, audience.excludedUnknown);
        assertEquals(1, audience.excludedNoPhone);
        assertEquals(1, audience.excludedDuplicate);
    }

    @Test
    void segmentFiltersChannelStageTagConvertedAndStamp() {
        Lead vip = lead(1L, "60121111111", Boolean.TRUE);
        vip.setStatus(LeadStatus.CONVERTED);
        vip.setConverted(true);
        vip.setCrmTags("vip, facial");
        vip.setLoyaltyStamps(8);
        Lead other = lead(2L, "60122222222", Boolean.TRUE);
        other.setStatus(LeadStatus.NEW);
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Arrays.asList(vip, other));

        Map<String, Object> segment = new HashMap<String, Object>();
        segment.put("channel", "whatsapp");
        segment.put("stage", "CONVERTED");
        segment.put("tag", "vip");
        segment.put("converted", "yes");
        segment.put("stamp", "yes");
        CampaignService.Audience audience = campaigns.resolveAudience(tenant(), segment);
        assertEquals(1, audience.eligible.size());
        assertEquals(Long.valueOf(1L), audience.eligible.get(0).getId());
    }

    @Test
    void optKeywordsAreWholeMessageOnly() {
        assertEquals(Boolean.FALSE, CampaignService.optKeyword("STOP"));
        assertEquals(Boolean.FALSE, CampaignService.optKeyword("berhenti"));
        assertEquals(Boolean.FALSE, CampaignService.optKeyword("停止"));
        assertEquals(Boolean.TRUE, CampaignService.optKeyword("START"));
        assertNull(CampaignService.optKeyword("please stop sending me the price list"));
        assertNull(CampaignService.optKeyword("book tomorrow"));
    }

    @Test
    void stopKeywordOptsOutAndConfirms() {
        Lead lead = lead(1L, "60121111111", Boolean.TRUE);
        when(leadRepo.findByTenantIdAndWaUser(7L, "60121111111")).thenReturn(Optional.of(lead));
        String reply = campaigns.handleOptKeyword(tenant(), "60121111111", "STOP");
        assertNotNull(reply);
        assertEquals(Boolean.FALSE, lead.getWaOptIn());
        assertEquals("keyword", lead.getWaOptInSource());
        verify(leadRepo).save(lead);
    }

    @Test
    void previewCountsRecipientsAndCost() {
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Arrays.asList(
                lead(1L, "60121111111", Boolean.TRUE), lead(2L, "60122222222", Boolean.TRUE),
                lead(3L, "60123333333", Boolean.FALSE)));
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.APPROVED)));
        when(meta.rateRm("MARKETING")).thenReturn(0.13);
        when(campaignRepo.findByTenantIdAndTemplateNameAndSentAtAfter(eq(7L), eq("promo_august"), any(Instant.class)))
                .thenReturn(Collections.<WaCampaign>emptyList());

        Map<String, Object> preview = campaigns.preview(tenant(), new HashMap<String, Object>(), 3L);
        assertEquals(2, preview.get("recipients"));
        assertEquals(1, preview.get("excludedOptOut"));
        assertEquals(0.26, (Double) preview.get("estimatedCostRm"), 0.001);
        assertEquals(Boolean.TRUE, preview.get("templateApproved"));
    }

    @Test
    void createRejectsUnapprovedTemplateForSend() {
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.PENDING)));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("templateId", 3L);
        body.put("mode", "now");
        body.put("ownerConfirmed", true);
        assertThrows(IllegalArgumentException.class, () -> campaigns.create(tenant(), body));
        verify(campaignRepo, never()).save(any(WaCampaign.class));
    }

    @Test
    void createIsIdempotentOnClientRequestId() {
        WaCampaign existing = new WaCampaign();
        existing.setId(9L);
        existing.setTenantId(7L);
        when(campaignRepo.findByTenantIdAndClientRequestId(7L, "req-1")).thenReturn(Optional.of(existing));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("clientRequestId", "req-1");
        body.put("templateId", 3L);
        body.put("mode", "now");
        assertEquals(Long.valueOf(9L), campaigns.create(tenant(), body).getId());
        verify(campaignRepo, never()).save(any(WaCampaign.class));
    }

    @Test
    void executeSendSkipsOptedOutAtSendTimeAndRecordsWamid() {
        Tenant tenant = tenant();
        Lead ok = lead(1L, "60121111111", Boolean.TRUE);
        Lead flipped = lead(2L, "60122222222", Boolean.TRUE);
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L)).thenReturn(Arrays.asList(ok, flipped));
        when(leadRepo.findById(1L)).thenReturn(Optional.of(ok));
        // Opted out after the audience was resolved, before their send.
        Lead flippedNow = lead(2L, "60122222222", Boolean.FALSE);
        when(leadRepo.findById(2L)).thenReturn(Optional.of(flippedNow));

        WaCampaign campaign = new WaCampaign();
        campaign.setId(11L);
        campaign.setTenantId(7L);
        campaign.setName("August promo");
        campaign.setTemplateName("promo_august");
        campaign.setTemplateLanguage("en");
        campaign.setCategory("MARKETING");
        campaign.setStatus(WaCampaign.SENDING);
        campaign.setSegmentJson("{}");
        campaign.setVariablesJson("[\"{name}\",\"August promo\"]");
        when(campaignRepo.findById(11L)).thenReturn(Optional.of(campaign));
        when(tenantRepo.findById(7L)).thenReturn(Optional.of(tenant));
        when(meta.rateRm("MARKETING")).thenReturn(0.13);
        when(meta.sendTemplate(eq("123456"), eq("60121111111"), eq("promo_august"), eq("en"), anyList()))
                .thenReturn("wamid.1");

        final List<WaCampaignRecipient> stored = new ArrayList<WaCampaignRecipient>();
        when(recipientRepo.findByCampaignIdOrderByIdAsc(11L)).thenAnswer(invocation -> new ArrayList<WaCampaignRecipient>(stored));
        when(recipientRepo.save(any(WaCampaignRecipient.class))).thenAnswer(invocation -> {
            WaCampaignRecipient r = invocation.getArgument(0);
            if (!stored.contains(r)) {
                stored.add(r);
            }
            return r;
        });
        when(campaignRepo.save(any(WaCampaign.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(recipientRepo.claimRecipient(any(), anyString(), anyString())).thenReturn(1);

        campaigns.executeSend(11L);

        assertEquals(2, stored.size());
        assertEquals(WaCampaignRecipient.SENT, stored.get(0).getStatus());
        assertEquals("wamid.1", stored.get(0).getWamid());
        assertEquals(WaCampaignRecipient.SKIPPED_OPTOUT, stored.get(1).getStatus());
        assertEquals(WaCampaign.SENT, campaign.getStatus());
        verify(meta, never()).sendTemplate(anyString(), eq("60122222222"), anyString(), anyString(), anyList());
    }

    @Test
    void webhookStatusAndReplyTracking() {
        WaCampaignRecipient recipient = new WaCampaignRecipient();
        recipient.setId(5L);
        recipient.setCampaignId(11L);
        recipient.setTenantId(7L);
        recipient.setWaUser("60121111111");
        recipient.setStatus(WaCampaignRecipient.SENT);
        recipient.setWamid("wamid.1");
        recipient.setSentAt(Instant.now());
        when(recipientRepo.findByWamid("wamid.1")).thenReturn(Optional.of(recipient));

        campaigns.noteStatus("wamid.1", "delivered", null);
        assertEquals(WaCampaignRecipient.DELIVERED, recipient.getStatus());
        assertNotNull(recipient.getDeliveredAt());
        campaigns.noteStatus("wamid.1", "read", null);
        assertEquals(WaCampaignRecipient.READ, recipient.getStatus());
        assertNotNull(recipient.getReadAt());

        when(recipientRepo.findByTenantIdAndWaUserAndRepliedAtIsNullOrderByCreatedAtDesc(7L, "60121111111"))
                .thenReturn(Collections.singletonList(recipient));
        campaigns.noteInboundReply(tenant(), "60121111111");
        assertEquals(WaCampaignRecipient.REPLIED, recipient.getStatus());
        assertNotNull(recipient.getRepliedAt());
    }

    private WaTemplate reminderTemplate(String status) {
        WaTemplate t = new WaTemplate();
        t.setId(5L); t.setTenantId(7L); t.setName("appointment_reminder");
        t.setLanguage("en"); t.setCategory("UTILITY"); t.setStatus(status);
        t.setBodyText(CampaignService.REMINDER_TEMPLATE_BODY);
        return t;
    }

    private void emptyMetaTemplates() throws Exception {
        when(meta.listTemplates(any(), any())).thenReturn(new ObjectMapper().readTree("[]"));
        when(templateRepo.save(any(WaTemplate.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void ensureReminderTemplateEmptySubmitsUtilityToMeta() throws Exception {
        emptyMetaTemplates();
        when(templateRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.<WaTemplate>emptyList());
        when(templateRepo.findByTenantIdAndNameAndLanguage(7L, "appointment_reminder", "en"))
                .thenReturn(Optional.empty(), Optional.of(reminderTemplate(WaTemplate.PENDING)));
        when(meta.createTemplate(any(), any(), eq("appointment_reminder"), eq("en"), eq("UTILITY"),
                eq(CampaignService.REMINDER_TEMPLATE_BODY), anyList())).thenReturn("meta-1");

        CampaignService.ReminderTemplateResult r =
                campaigns.ensureReminderTemplate(tenant(), "appointment_reminder");

        assertEquals(WaTemplate.PENDING, r.status);
        assertTrue(r.message.contains("submitted to Meta"), r.message);
        verify(meta).createTemplate(any(), any(), eq("appointment_reminder"), eq("en"),
                eq("UTILITY"), eq(CampaignService.REMINDER_TEMPLATE_BODY), anyList());
    }

    @Test
    void ensureReminderTemplatePendingDoesNotResubmit() throws Exception {
        emptyMetaTemplates();
        when(templateRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(Collections.singletonList(reminderTemplate(WaTemplate.PENDING)));

        CampaignService.ReminderTemplateResult r =
                campaigns.ensureReminderTemplate(tenant(), "appointment_reminder");

        assertEquals(WaTemplate.PENDING, r.status);
        verify(meta, never()).createTemplate(any(), any(), anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void ensureReminderTemplateRejectedDoesNotAutoResubmit() throws Exception {
        emptyMetaTemplates();
        WaTemplate rejected = reminderTemplate(WaTemplate.REJECTED);
        rejected.setRejectionReason("INVALID_FORMAT");
        when(templateRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(Collections.singletonList(rejected));

        CampaignService.ReminderTemplateResult r =
                campaigns.ensureReminderTemplate(tenant(), "appointment_reminder");

        assertEquals(WaTemplate.REJECTED, r.status);
        assertTrue(r.message.contains("INVALID_FORMAT"), r.message);
        verify(meta, never()).createTemplate(any(), any(), anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void ensureReminderTemplateApprovedAfterSyncIsUsed() throws Exception {
        when(meta.listTemplates(any(), any())).thenReturn(new ObjectMapper().readTree(
                "[{\"name\":\"appointment_reminder\",\"language\":\"en\",\"category\":\"UTILITY\","
                + "\"status\":\"APPROVED\",\"id\":\"m1\",\"components\":[{\"type\":\"BODY\","
                + "\"text\":\"Reminder: your appointment is {{1}}. See you then.\"}]}]"));
        when(templateRepo.findByTenantIdAndNameAndLanguage(7L, "appointment_reminder", "en"))
                .thenReturn(Optional.empty());
        when(templateRepo.save(any(WaTemplate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(templateRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(Collections.singletonList(reminderTemplate(WaTemplate.APPROVED)));

        CampaignService.ReminderTemplateResult r =
                campaigns.ensureReminderTemplate(tenant(), "appointment_reminder");

        assertTrue(r.approved());
        verify(meta, never()).createTemplate(any(), any(), anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void templateVariableCountAndStatusNormalize() {
        assertEquals(2, WaTemplate.countVariables("Hi {{1}}, {{2}} — {{1}} again"));
        assertEquals(0, WaTemplate.countVariables("No variables"));
        assertEquals("APPROVED", CampaignService.normalizeStatus("approved"));
        assertEquals("PENDING", CampaignService.normalizeStatus("IN_APPEAL"));
        assertTrue(template(WaTemplate.APPROVED).isApproved());
    }

    @Test
    void birthdayDueDedupesPerYearAndHandlesFeb29() {
        Lead lead = lead(1, "60121111111", true);
        lead.setBirthday("1990-05-20");
        assertTrue(CampaignService.birthdayDue(lead, java.time.LocalDate.of(2026, 5, 20)));
        assertTrue(!CampaignService.birthdayDue(lead, java.time.LocalDate.of(2026, 5, 21)));
        lead.setBirthdayLastSentYear(2026);
        assertTrue(!CampaignService.birthdayDue(lead, java.time.LocalDate.of(2026, 5, 20)));
        assertTrue(CampaignService.birthdayDue(lead, java.time.LocalDate.of(2027, 5, 20)));
        lead.setBirthday("2000-02-29");
        lead.setBirthdayLastSentYear(null);
        assertTrue(CampaignService.birthdayDue(lead, java.time.LocalDate.of(2027, 2, 28)));
        assertEquals("2000-05-20", CampaignService.parseBirthdayInput("20/05").toString());
        assertEquals("1990-05-20", CampaignService.parseBirthdayInput("20/05/1990").toString());
        assertNull(CampaignService.parseBirthdayInput("hello"));
    }

    @Test
    void birthdayRunSkipsOptOutAndUnapprovedTemplate() {
        Tenant tenant = tenant();
        tenant.setBirthdayEnabled(true);
        Lead optedIn = lead(1, "60121111111", true);
        optedIn.setBirthday("1990-12-31");
        Lead optedOut = lead(2, "60122222222", false);
        optedOut.setBirthday("1990-12-31");
        Lead unknown = lead(3, "60123333333", null);
        unknown.setBirthday("1990-12-31");
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Arrays.asList(optedIn, optedOut, unknown));
        when(templateRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.emptyList());
        Map<String, Object> out = campaigns.runBirthdayAutomation(tenant,
                java.time.LocalDate.of(2026, 12, 31));
        assertEquals(1, out.get("due"));
        assertEquals(0, out.get("sent"));
        assertTrue(String.valueOf(out.get("error")).contains("not approved"));
        verify(meta, never()).sendTemplate(anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    void birthdayRunSendsApprovedTemplateOnce() {
        Tenant tenant = tenant();
        tenant.setBirthdayEnabled(true);
        tenant.setBirthdayTreat("RM50 off");
        Lead optedIn = lead(1, "60121111111", true);
        optedIn.setBirthday("1990-12-31");
        WaTemplate tpl = new WaTemplate();
        tpl.setTenantId(7L);
        tpl.setName("birthday_treat");
        tpl.setLanguage("en");
        tpl.setCategory("MARKETING");
        tpl.setStatus(WaTemplate.APPROVED);
        tpl.setBodyText("Happy birthday, {{1}}! {{2}} treat: {{3}}");
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(optedIn));
        when(templateRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(Collections.singletonList(tpl));
        when(meta.sendTemplate(anyString(), anyString(), anyString(), anyString(), anyList()))
                .thenReturn("wamid.1");
        Map<String, Object> out = campaigns.runBirthdayAutomation(tenant,
                java.time.LocalDate.of(2026, 12, 31));
        assertEquals(1, out.get("sent"));
        assertEquals(Integer.valueOf(2026), optedIn.getBirthdayLastSentYear());
        // Second run same day: deduped by year.
        Map<String, Object> again = campaigns.runBirthdayAutomation(tenant,
                java.time.LocalDate.of(2026, 12, 31));
        assertEquals(0, again.get("sent"));
    }

    @Test
    void consentReplyRecordsOptInAndBirthday() {
        Tenant tenant = tenant();
        Lead lead = lead(1, "60121111111", null);
        lead.setIntakePending("wa_opt_in");
        when(leadRepo.findByTenantIdAndWaUser(7L, "60121111111")).thenReturn(Optional.of(lead));
        String reply = campaigns.handleConsentReply(tenant, "60121111111", "YES");
        assertTrue(reply.contains("birthday"));
        assertEquals(Boolean.TRUE, lead.getWaOptIn());
        assertEquals("chat", lead.getWaOptInSource());
        assertNotNull(lead.getWaOptInAt());
        String saved = campaigns.handleConsentReply(tenant, "60121111111", "20/05");
        assertTrue(saved.contains("Saved"));
        assertEquals("2000-05-20", lead.getBirthday());
    }

    // ---------- P1b: segmentation, opt-in history, drip, owner confirm ----------

    @Test
    void segmentFiltersLastInteractionBookingStatusAndExactTag() {
        Lead recentConfirmed = lead(1L, "60121111111", Boolean.TRUE);
        recentConfirmed.setCrmTags("vip, facial");
        recentConfirmed.setLastMessageAt(Instant.now().minus(2, java.time.temporal.ChronoUnit.HOURS));
        Lead oldPending = lead(2L, "60122222222", Boolean.TRUE);
        oldPending.setCrmTags("vip2");
        oldPending.setLastMessageAt(Instant.now().minus(60, java.time.temporal.ChronoUnit.DAYS));
        Lead neverNoBooking = lead(3L, "60123333333", Boolean.TRUE);
        neverNoBooking.setLastMessageAt(null);
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Arrays.asList(recentConfirmed, oldPending, neverNoBooking));
        BookingRequest confirmed = new BookingRequest();
        confirmed.setTenantId(7L); confirmed.setLeadId(1L); confirmed.setWaUser("60121111111");
        confirmed.setStatus(BookingRequest.CONFIRMED);
        BookingRequest pending = new BookingRequest();
        pending.setTenantId(7L); pending.setLeadId(2L); pending.setWaUser("60122222222");
        pending.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        when(bookingRepo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Arrays.asList(confirmed, pending));

        Map<String, Object> seg = new HashMap<String, Object>();
        seg.put("tag", "vip"); // exact token: must not match vip2
        seg.put("lastInteraction", "within_24h");
        seg.put("bookingStatus", "confirmed");
        CampaignService.Audience a = campaigns.resolveAudience(tenant(), seg);
        assertEquals(1, a.eligible.size());
        assertEquals(Long.valueOf(1L), a.eligible.get(0).getId());

        Map<String, Object> seg2 = new HashMap<String, Object>();
        seg2.put("lastInteraction", "over_30d");
        seg2.put("bookingStatus", "pending");
        CampaignService.Audience b = campaigns.resolveAudience(tenant(), seg2);
        assertEquals(1, b.eligible.size());
        assertEquals(Long.valueOf(2L), b.eligible.get(0).getId());

        Map<String, Object> seg3 = new HashMap<String, Object>();
        seg3.put("bookingStatus", "none");
        CampaignService.Audience c = campaigns.resolveAudience(tenant(), seg3);
        assertEquals(1, c.eligible.size());
        assertEquals(Long.valueOf(3L), c.eligible.get(0).getId());
    }

    @Test
    void optInChangesAppendHistoryRecordsWithSourceAndActor() {
        Lead lead = lead(1L, "60121111111", Boolean.TRUE);
        when(leadRepo.findByTenantIdAndWaUser(7L, "60121111111")).thenReturn(Optional.of(lead));
        campaigns.handleOptKeyword(tenant(), "60121111111", "STOP");
        campaigns.handleOptKeyword(tenant(), "60121111111", "START");
        when(leadRepo.findById(1L)).thenReturn(Optional.of(lead));
        campaigns.setOptIn(tenant(), 1L, false, "staff", "owner@demo.my");
        org.mockito.ArgumentCaptor<WaOptInRecord> captor =
                org.mockito.ArgumentCaptor.forClass(WaOptInRecord.class);
        verify(optInRepo, org.mockito.Mockito.times(3)).save(captor.capture());
        assertEquals(false, captor.getAllValues().get(0).isOptIn());
        assertEquals("keyword", captor.getAllValues().get(0).getSource());
        assertEquals(true, captor.getAllValues().get(1).isOptIn());
        assertEquals("staff", captor.getAllValues().get(2).getSource());
        assertEquals("owner@demo.my", captor.getAllValues().get(2).getActor());
        for (WaOptInRecord r : captor.getAllValues()) {
            assertEquals(Long.valueOf(7L), r.getTenantId());
            assertNotNull(r.getCreatedAt());
        }
        // STOP from a number with no lead row is still recorded.
        when(leadRepo.findByTenantIdAndWaUser(7L, "60129999999")).thenReturn(Optional.empty());
        campaigns.handleOptKeyword(tenant(), "60129999999", "berhenti");
        verify(optInRepo, org.mockito.Mockito.times(4)).save(any(WaOptInRecord.class));
    }

    @Test
    void previewCountsInsideAndOutside24hAndDripCost() {
        Lead inside = lead(1L, "60121111111", Boolean.TRUE);
        inside.setLastMessageAt(Instant.now().minus(1, java.time.temporal.ChronoUnit.HOURS));
        Lead outside = lead(2L, "60122222222", Boolean.TRUE);
        outside.setLastMessageAt(Instant.now().minus(3, java.time.temporal.ChronoUnit.DAYS));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Arrays.asList(inside, outside));
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.APPROVED)));
        when(meta.rateRm("MARKETING")).thenReturn(0.10);
        when(campaignRepo.findByTenantIdAndTemplateNameAndSentAtAfter(eq(7L), eq("promo_august"), any(Instant.class)))
                .thenReturn(Collections.<WaCampaign>emptyList());
        Map<String, Object> step = new HashMap<String, Object>();
        step.put("delayDays", 3);
        step.put("templateId", 3L);
        Map<String, Object> preview = campaigns.preview(tenant(), new HashMap<String, Object>(), 3L,
                Collections.singletonList(step));
        assertEquals(2, preview.get("recipients"));
        assertEquals(1, preview.get("inside24h"));
        assertEquals(1, preview.get("outside24h"));
        assertEquals(Boolean.TRUE, preview.get("requiresApprovedTemplate"));
        assertEquals(1, preview.get("dripSteps"));
        assertEquals(0.20, (Double) preview.get("firstSendCostRm"), 0.001);
        assertEquals(0.40, (Double) preview.get("estimatedCostRm"), 0.001);
    }

    private Map<String, Object> dripBody(String mode) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", "Winback");
        body.put("templateId", 3L);
        body.put("mode", mode);
        body.put("ownerConfirmed", true);
        body.put("clientRequestId", "req-drip");
        Map<String, Object> step1 = new HashMap<String, Object>();
        step1.put("delayDays", 3); step1.put("templateId", 3L);
        Map<String, Object> step2 = new HashMap<String, Object>();
        step2.put("delayDays", 7); step2.put("templateId", 3L);
        body.put("dripSteps", Arrays.asList(step1, step2));
        return body;
    }

    @Test
    void dripCreateSchedulesStepsWithDelaysAndOwnerConfirmRecorded() {
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.APPROVED)));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(lead(1L, "60121111111", Boolean.TRUE)));
        when(meta.rateRm("MARKETING")).thenReturn(0.10);
        final List<WaCampaign> saved = new ArrayList<WaCampaign>();
        when(campaignRepo.save(any(WaCampaign.class))).thenAnswer(inv -> {
            WaCampaign c = inv.getArgument(0);
            if (c.getId() == null) c.setId(100L + saved.size());
            saved.add(c);
            return c;
        });
        Map<String, Object> body = dripBody("schedule");
        body.put("scheduledAt", Instant.now().plus(1, java.time.temporal.ChronoUnit.DAYS).toString());
        WaCampaign root = campaigns.create(tenant(), body, "owner@demo.my");
        assertEquals(Integer.valueOf(1), root.getDripStep());
        assertEquals("owner@demo.my", root.getConfirmedBy());
        assertNotNull(root.getConfirmedAt());
        assertEquals(3, saved.size());
        assertEquals(Integer.valueOf(2), saved.get(1).getDripStep());
        assertEquals(Integer.valueOf(3), saved.get(1).getDripDelayDays());
        assertEquals(root.getId(), saved.get(1).getParentCampaignId());
        assertEquals("req-drip:step2", saved.get(1).getClientRequestId());
        assertEquals(WaCampaign.SCHEDULED, saved.get(1).getStatus());
        assertEquals(Integer.valueOf(7), saved.get(2).getDripDelayDays());
        long gapDays = java.time.temporal.ChronoUnit.DAYS.between(
                saved.get(1).getScheduledAt(), saved.get(2).getScheduledAt());
        assertEquals(4L, gapDays);
    }

    @Test
    void sendWithoutOwnerConfirmationIsRejected() {
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.APPROVED)));
        Map<String, Object> body = dripBody("now");
        body.remove("ownerConfirmed");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> campaigns.create(tenant(), body, "staff@demo.my"));
        assertTrue(e.getMessage().contains("Owner confirmation"), e.getMessage());
        verify(campaignRepo, never()).save(any(WaCampaign.class));

        WaCampaign draft = new WaCampaign();
        draft.setId(11L); draft.setTenantId(7L); draft.setStatus(WaCampaign.DRAFT);
        when(campaignRepo.findByIdAndTenantId(11L, 7L)).thenReturn(Optional.of(draft));
        assertThrows(IllegalArgumentException.class,
                () -> campaigns.sendNow(tenant(), 11L, "owner@demo.my", false));
    }

    @Test
    void dripRejectsUnapprovedStepAndBadDelays() {
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.PENDING)));
        Map<String, Object> body = dripBody("draft");
        body.put("templateId", 3L);
        // Draft may hold unapproved templates; sending may not.
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(lead(1L, "60121111111", Boolean.TRUE)));
        when(campaignRepo.save(any(WaCampaign.class))).thenAnswer(inv -> inv.getArgument(0));
        campaigns.create(tenant(), body, null);
        Map<String, Object> sendBody = dripBody("now");
        // main template unapproved already blocks; make main approved, step pending via second template
        WaTemplate approved = template(WaTemplate.APPROVED);
        WaTemplate pending = template(WaTemplate.PENDING);
        pending.setId(4L); pending.setName("winback_2");
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(approved));
        when(templateRepo.findByIdAndTenantId(4L, 7L)).thenReturn(Optional.of(pending));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) sendBody.get("dripSteps");
        steps.get(0).put("templateId", 4L);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> campaigns.create(tenant(), sendBody, "owner@demo.my"));
        assertTrue(e.getMessage().contains("24-hour"), e.getMessage());
        // Out-of-order delays rejected.
        steps.get(0).put("templateId", 3L);
        steps.get(0).put("delayDays", 7);
        steps.get(1).put("delayDays", 3);
        assertThrows(IllegalArgumentException.class,
                () -> campaigns.create(tenant(), sendBody, "owner@demo.my"));
    }

    @Test
    void cancelRootCancelsPendingDripSteps() {
        WaCampaign root = new WaCampaign();
        root.setId(11L); root.setTenantId(7L); root.setStatus(WaCampaign.SCHEDULED);
        WaCampaign child = new WaCampaign();
        child.setId(12L); child.setTenantId(7L); child.setStatus(WaCampaign.SCHEDULED);
        child.setParentCampaignId(11L); child.setDripStep(2);
        WaCampaign sentChild = new WaCampaign();
        sentChild.setId(13L); sentChild.setTenantId(7L); sentChild.setStatus(WaCampaign.SENT);
        sentChild.setParentCampaignId(11L); sentChild.setDripStep(3);
        when(campaignRepo.findByIdAndTenantId(11L, 7L)).thenReturn(Optional.of(root));
        when(campaignRepo.findByParentCampaignIdOrderByDripStepAsc(11L))
                .thenReturn(Arrays.asList(child, sentChild));
        when(campaignRepo.save(any(WaCampaign.class))).thenAnswer(inv -> inv.getArgument(0));
        campaigns.cancel(tenant(), 11L);
        assertEquals(WaCampaign.CANCELLED, root.getStatus());
        assertEquals(WaCampaign.CANCELLED, child.getStatus());
        assertEquals(WaCampaign.SENT, sentChild.getStatus());
    }

    @Test
    void schedulerClaimLoserDoesNotDispatch() {
        WaCampaign due = new WaCampaign();
        due.setId(11L); due.setTenantId(7L); due.setStatus(WaCampaign.SCHEDULED);
        due.setUpdatedAt(Instant.now());
        when(campaignRepo.findByStatusAndScheduledAtLessThanEqual(eq(WaCampaign.SCHEDULED), any(Instant.class)))
                .thenReturn(Collections.singletonList(due));
        when(campaignRepo.findByStatusAndUpdatedAtLessThan(eq(WaCampaign.SENDING), any(Instant.class)))
                .thenReturn(Collections.<WaCampaign>emptyList());
        when(campaignRepo.claimStatus(eq(11L), eq(WaCampaign.SCHEDULED), eq(WaCampaign.SENDING), any(Instant.class)))
                .thenReturn(0);
        campaigns.sendDueCampaigns();
        // Loser never loads/executes the campaign.
        verify(campaignRepo, never()).findById(11L);
    }

    @Test
    void executeSendRerunDoesNotResendHistory() {
        WaCampaign campaign = new WaCampaign();
        campaign.setId(11L); campaign.setTenantId(7L); campaign.setCategory("MARKETING");
        campaign.setStatus(WaCampaign.SENDING); campaign.setSegmentJson("{}");
        campaign.setVariablesJson("[]"); campaign.setTemplateName("promo_august");
        campaign.setTemplateLanguage("en");
        WaCampaignRecipient done = new WaCampaignRecipient();
        done.setId(1L); done.setCampaignId(11L); done.setTenantId(7L);
        done.setWaUser("60121111111"); done.setStatus(WaCampaignRecipient.DELIVERED);
        done.setSentAt(Instant.now());
        when(campaignRepo.findById(11L)).thenReturn(Optional.of(campaign));
        when(tenantRepo.findById(7L)).thenReturn(Optional.of(tenant()));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(lead(1L, "60121111111", Boolean.TRUE)));
        when(recipientRepo.findByCampaignIdOrderByIdAsc(11L))
                .thenReturn(Collections.singletonList(done));
        when(meta.rateRm("MARKETING")).thenReturn(0.10);
        when(campaignRepo.save(any(WaCampaign.class))).thenAnswer(inv -> inv.getArgument(0));
        campaigns.executeSend(11L);
        verify(meta, never()).sendTemplate(anyString(), anyString(), anyString(), anyString(), anyList());
        assertEquals(WaCampaign.SENT, campaign.getStatus());
    }

    @Test
    void emptyAudienceSendAndDripRejected() {
        when(templateRepo.findByIdAndTenantId(3L, 7L)).thenReturn(Optional.of(template(WaTemplate.APPROVED)));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(lead(1L, "60121111111", Boolean.FALSE)));
        assertThrows(IllegalArgumentException.class,
                () -> campaigns.create(tenant(), dripBody("now"), "owner@demo.my"));
        verify(campaignRepo, never()).save(any(WaCampaign.class));
    }

    @Test
    void newCampaignColumnsAreNullableForOldDatabase() throws Exception {
        for (String field : Arrays.asList("parentCampaignId", "dripStep", "dripDelayDays",
                "confirmedBy", "confirmedAt")) {
            javax.persistence.Column col = WaCampaign.class.getDeclaredField(field)
                    .getAnnotation(javax.persistence.Column.class);
            assertTrue(col == null || col.nullable(), field + " must be nullable for old rows");
        }
        // Pre-drip row shape: all new fields null, view still renders.
        WaCampaign old = new WaCampaign();
        old.setId(1L); old.setTenantId(7L); old.setName("Old"); old.setStatus(WaCampaign.SENT);
        when(recipientRepo.findByCampaignIdOrderByIdAsc(1L))
                .thenReturn(Collections.<WaCampaignRecipient>emptyList());
        when(campaignRepo.findByParentCampaignIdOrderByDripStepAsc(1L))
                .thenReturn(Collections.<WaCampaign>emptyList());
        Map<String, Object> view = campaigns.campaignView(old, true);
        assertNull(view.get("dripStep"));
        assertEquals(0, ((List<?>) view.get("dripSteps")).size());
    }
}
