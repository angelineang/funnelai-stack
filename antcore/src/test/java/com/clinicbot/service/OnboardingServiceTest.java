package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.SubscriptionStatus;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class OnboardingServiceTest {

    private final TenantRepository tenantRepo = mock(TenantRepository.class);
    private final CompanyChannelRepository channelRepo = mock(CompanyChannelRepository.class);
    private final KnowledgeDocumentRepository documentRepo = mock(KnowledgeDocumentRepository.class);
    private final KnowledgeChunkRepository chunkRepo = mock(KnowledgeChunkRepository.class);
    private final LeadRepository leadRepo = mock(LeadRepository.class);
    private final BookingServiceItemRepository serviceRepo = mock(BookingServiceItemRepository.class);
    private final WorkingHoursRepository hoursRepo = mock(WorkingHoursRepository.class);
    private final PromotionRepository promotionRepo = mock(PromotionRepository.class);
    private final KnowledgeIngestService ingest = mock(KnowledgeIngestService.class);

    private OnboardingService service;
    private Tenant tenant;
    private final List<Promotion> promos = new ArrayList<Promotion>();
    private final Map<String, Lead> leads = new HashMap<String, Lead>();

    @BeforeEach
    void setUp() {
        service = new OnboardingService(tenantRepo, channelRepo, documentRepo, chunkRepo, leadRepo,
                serviceRepo, hoursRepo, promotionRepo, ingest);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("acme");
        tenant.setName("Acme");
        tenant.setWhatsappFrom("60120000000");
        tenant.setPersonaPrompt(OnboardingService.DEFAULT_PERSONA);
        when(channelRepo.findByTenantId(7L)).thenReturn(Collections.<CompanyChannel>emptyList());
        when(documentRepo.findByTenantIdAndDocumentKey(eq(7L), anyString()))
                .thenReturn(Collections.emptyList());
        when(promotionRepo.findByTenantIdOrderByCreatedAtDesc(7L)).thenAnswer(inv -> promos);
        when(promotionRepo.save(any(Promotion.class))).thenAnswer(inv -> {
            Promotion promo = inv.getArgument(0);
            promos.add(promo);
            return promo;
        });
        when(leadRepo.findByTenantIdAndWaUser(eq(7L), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(leads.get(inv.getArgument(1))));
        when(leadRepo.save(any(Lead.class))).thenAnswer(inv -> {
            Lead lead = inv.getArgument(0);
            leads.put(lead.getWaUser(), lead);
            return lead;
        });
        when(serviceRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.emptyList());
        when(documentRepo.findByTenantId(7L)).thenReturn(Collections.<KnowledgeDocument>emptyList());
        when(hoursRepo.findByTenantIdOrderByDayOfWeekAsc(7L)).thenReturn(Collections.emptyList());
    }

    private KnowledgeDocument doc(String key, String status) {
        KnowledgeDocument doc = new KnowledgeDocument();
        doc.setTenantId(7L);
        doc.setDocumentKey(key);
        doc.setStatus(status);
        return doc;
    }

    private Map<String, Object> profileBody(String industry) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", "Acme Beauty");
        body.put("industry", industry);
        body.put("description", "Facials");
        return body;
    }

    @Test
    void profileSeedsTemplateOnceAndNeverOverwritesPersona() {
        Map<String, Object> out = service.saveProfile(tenant, profileBody("beauty"));
        @SuppressWarnings("unchecked")
        Map<String, Object> seeded = (Map<String, Object>) out.get("seeded");
        assertEquals(Boolean.TRUE, seeded.get("knowledge"));
        assertEquals(Boolean.TRUE, seeded.get("promo"));
        assertEquals(Boolean.TRUE, seeded.get("persona"));
        assertEquals(1, promos.size());
        assertFalse(promos.get(0).isActive());
        assertTrue(tenant.getPersonaPrompt().contains("beauty"));
        verify(ingest, times(1)).ingestText(eq(tenant), anyString(), anyString(),
                eq("onboarding-template"), eq("onboarding-template-beauty"));

        // Customise, save again: nothing re-seeded, persona kept.
        tenant.setPersonaPrompt("My own persona");
        Map<String, Object> again = service.saveProfile(tenant, profileBody("beauty"));
        @SuppressWarnings("unchecked")
        Map<String, Object> seededAgain = (Map<String, Object>) again.get("seeded");
        assertEquals(Boolean.FALSE, seededAgain.get("knowledge"));
        assertEquals("My own persona", tenant.getPersonaPrompt());
        assertEquals(1, promos.size());
        verify(ingest, times(1)).ingestText(any(Tenant.class), anyString(), anyString(), anyString(), anyString());
        assertTrue(((List<?>) again.get("doneSteps")).contains(Integer.valueOf(1)));
        assertEquals(Integer.valueOf(2), again.get("currentStep"));
    }

    @Test
    void unknownIndustryRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.saveProfile(tenant, profileBody("space")));
    }

    @Test
    void skipAndResumePersist() {
        service.progress(tenant, 2, "skip");
        Map<String, Object> out = service.state(tenant);
        assertEquals(Integer.valueOf(3), out.get("currentStep"));
        assertTrue(((List<?>) out.get("skippedSteps")).contains(Integer.valueOf(2)));
        service.progress(tenant, 2, "done");
        out = service.state(tenant);
        assertTrue(((List<?>) out.get("doneSteps")).contains(Integer.valueOf(2)));
        assertFalse(((List<?>) out.get("skippedSteps")).contains(Integer.valueOf(2)));
        assertThrows(IllegalArgumentException.class, () -> service.progress(tenant, 6, "skip"));
    }

    @Test
    void contactsRequireAttestationForOptIn() {
        String csv = "name,phone\nAisha,012-345 6789\n";
        assertThrows(IllegalArgumentException.class,
                () -> service.importContacts(tenant, csv, true, false));
        assertTrue(leads.isEmpty());
    }

    @Test
    void contactsImportDedupesNormalisesAndKeepsOptOut() {
        Lead existing = new Lead();
        existing.setTenantId(7L);
        existing.setWaUser("60123456789");
        existing.setWaOptIn(Boolean.FALSE);
        leads.put("60123456789", existing);
        String csv = "name,phone,opt_in\nAisha,012-345 6789,yes\n\"Tan, Mei\",+60 19-888 7777,yes\nBad,123,yes\n";
        Map<String, Object> out = service.importContacts(tenant, csv, true, true);
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) out.get("importResult");
        assertEquals(Integer.valueOf(1), result.get("imported"));
        assertEquals(Integer.valueOf(1), result.get("updated"));
        assertEquals(Integer.valueOf(1), result.get("skipped"));
        // STOP opt-out survives an attested import.
        assertEquals(Boolean.FALSE, leads.get("60123456789").getWaOptIn());
        assertEquals(Boolean.TRUE, leads.get("60198887777").getWaOptIn());
        assertEquals("import", leads.get("60198887777").getWaOptInSource());
        assertEquals("Tan, Mei", leads.get("60198887777").getName());
        assertTrue(((List<?>) out.get("doneSteps")).contains(Integer.valueOf(4)));
    }

    @Test
    void completeBlockedUntilChannelAndKnowledgeExist() {
        service.saveProfile(tenant, profileBody("fnb"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.complete(tenant));
        assertTrue(ex.getMessage().contains("channel"));
        assertTrue(ex.getMessage().contains("knowledge"));

        tenant.setMetaPhoneNumberId("123456");
        when(documentRepo.findByTenantId(7L)).thenReturn(
                Collections.singletonList(doc("price-list", null)));
        Map<String, Object> out = service.complete(tenant);
        assertEquals(Boolean.TRUE, out.get("completed"));
        @SuppressWarnings("unchecked")
        Map<String, Object> health = (Map<String, Object>) out.get("health");
        assertEquals(Boolean.TRUE, health.get("ready"));
        // profile 10 + channel 25 + knowledge 20 + billing (trialing) 10.
        assertEquals(Integer.valueOf(65), health.get("score"));
    }

    @Test
    void existingSetupCountsAsDoneOnResume() {
        tenant.setMetaPhoneNumberId("123456");
        when(documentRepo.findByTenantId(7L)).thenReturn(java.util.Arrays.asList(
                doc("a", null), doc("b", null), doc("c", null)));
        when(leadRepo.countByTenantId(7L)).thenReturn(9L);
        Map<String, Object> out = service.state(tenant);
        List<?> done = (List<?>) out.get("doneSteps");
        assertTrue(done.contains(Integer.valueOf(2)));
        assertTrue(done.contains(Integer.valueOf(3)));
        assertTrue(done.contains(Integer.valueOf(4)));
        assertEquals(Boolean.FALSE, out.get("completed"));
    }

    @Test
    void csvAndPhoneHelpers() {
        assertEquals("60123456789", OnboardingService.normalizePhone("012-345 6789"));
        assertEquals("60198887777", OnboardingService.normalizePhone("+60 19-888 7777"));
        assertEquals(null, OnboardingService.normalizePhone("123"));
        List<List<String>> rows = OnboardingService.parseCsv("a,\"b,c\"\r\n\"d\"\"e\",f\n");
        assertEquals("b,c", rows.get(0).get(1));
        assertEquals("d\"e", rows.get(1).get(0));
        verify(ingest, never()).ingestText(any(Tenant.class), anyString(), anyString(), anyString());
    }

    @Test
    void templateOnlyKnowledgeIsBlockerNotReady() {
        service.saveProfile(tenant, profileBody("beauty"));
        tenant.setMetaPhoneNumberId("123456");
        tenant.setMetaWabaId("99998888");
        when(documentRepo.findByTenantId(7L)).thenReturn(java.util.Arrays.asList(
                doc("onboarding-template-beauty", null), doc("broken", KnowledgeDocument.FAILED)));
        Map<String, Object> out = service.state(tenant);
        assertEquals(Long.valueOf(0), out.get("knowledgeCount"));
        assertEquals(Long.valueOf(1), out.get("templateKnowledgeCount"));
        assertEquals(Long.valueOf(1), out.get("failedKnowledgeCount"));
        @SuppressWarnings("unchecked")
        Map<String, Object> health = (Map<String, Object>) out.get("health");
        assertTrue(((List<?>) health.get("blockers")).contains("knowledgeTemplateOnly"));
        assertTrue(((List<?>) health.get("warnings")).contains("knowledgeFailed"));
        @SuppressWarnings("unchecked")
        Map<String, Object> next = (Map<String, Object>) health.get("nextAction");
        assertEquals("knowledgeTemplateOnly", next.get("code"));
        assertEquals("knowledge", next.get("fixPage"));
        assertThrows(IllegalArgumentException.class, () -> service.complete(tenant));
    }

    @Test
    void whatsappWithoutWabaWarnsAndFacebookLoginWithoutPageIsNotChannel() {
        service.saveProfile(tenant, profileBody("beauty"));
        tenant.setMetaPhoneNumberId("123456");
        when(documentRepo.findByTenantId(7L)).thenReturn(
                Collections.singletonList(doc("price-list", null)));
        Map<String, Object> out = service.state(tenant);
        @SuppressWarnings("unchecked")
        Map<String, Object> health = (Map<String, Object>) out.get("health");
        assertTrue(((List<?>) health.get("warnings")).contains("waba"));
        assertEquals(Boolean.FALSE, out.get("wabaSet"));

        // Facebook login token but no Page selected: not a channel.
        tenant.setMetaPhoneNumberId(null);
        CompanyChannel fb = new CompanyChannel();
        fb.setTenantId(7L);
        fb.setPlatform("facebook");
        fb.setAccessToken("token");
        when(channelRepo.findByTenantId(7L)).thenReturn(Collections.singletonList(fb));
        out = service.state(tenant);
        assertEquals(Boolean.FALSE, out.get("anyChannel"));
        assertEquals(Boolean.TRUE, out.get("facebookLoginOnly"));
        @SuppressWarnings("unchecked")
        Map<String, Object> health2 = (Map<String, Object>) out.get("health");
        assertTrue(((List<?>) health2.get("blockers")).contains("channel"));
        assertTrue(((List<?>) health2.get("warnings")).contains("facebookPage"));

        // Page selected but messaging scope known-missing: channel + warning.
        fb.setPageId("555");
        fb.setGrantedScopes("public_profile,pages_show_list");
        out = service.state(tenant);
        assertEquals(Boolean.TRUE, out.get("anyChannel"));
        assertTrue(String.valueOf(out.get("facebookMissingScopes")).contains("pages_messaging"));
        @SuppressWarnings("unchecked")
        Map<String, Object> health3 = (Map<String, Object>) out.get("health");
        assertTrue(((List<?>) health3.get("warnings")).contains("facebookScopes"));
    }

    @Test
    void billingPastDueBlocksAndStripeUnconfiguredWarns() {
        service.saveProfile(tenant, profileBody("beauty"));
        tenant.setMetaPhoneNumberId("123456");
        tenant.setMetaWabaId("99998888");
        tenant.setSubscriptionStatus(SubscriptionStatus.PAST_DUE);
        when(documentRepo.findByTenantId(7L)).thenReturn(
                Collections.singletonList(doc("price-list", null)));
        Map<String, Object> out = service.state(tenant);
        @SuppressWarnings("unchecked")
        Map<String, Object> billing = (Map<String, Object>) out.get("billing");
        assertEquals("PAST_DUE", billing.get("status"));
        assertEquals(Boolean.FALSE, billing.get("active"));
        @SuppressWarnings("unchecked")
        Map<String, Object> health = (Map<String, Object>) out.get("health");
        assertTrue(((List<?>) health.get("blockers")).contains("billing"));
        // Legacy test constructor: no Stripe config, mock off -> explicit warning.
        assertTrue(((List<?>) health.get("warnings")).contains("stripeNotConfigured"));
        @SuppressWarnings("unchecked")
        Map<String, Object> next = (Map<String, Object>) health.get("nextAction");
        assertEquals("billing", next.get("code"));
        assertEquals("billing", next.get("fixPage"));
        assertThrows(IllegalArgumentException.class, () -> service.complete(tenant));
    }

    @Test
    void skippedIsNotCompleteAndResumePointsAtFirstUnfinished() {
        service.progress(tenant, 1, "done");
        service.progress(tenant, 2, "skip");
        Map<String, Object> out = service.state(tenant);
        assertEquals(Integer.valueOf(16), out.get("progressPercent")); // 1/6 done
        assertEquals(Integer.valueOf(33), out.get("settledPercent")); // done+skipped
        assertEquals(Integer.valueOf(3), out.get("resumeStep"));
        assertTrue(out.get("completionPercent") instanceof Integer);
        assertTrue(out.get("nextAction") instanceof Map);
    }

    @Test
    void demoPreviewIsSampleAndNeverPersists() {
        Map<String, Object> demo = service.demoPreview(tenant);
        assertEquals(Boolean.TRUE, demo.get("sample"));
        assertEquals(Boolean.FALSE, demo.get("persisted"));
        assertFalse(((List<?>) demo.get("conversation")).isEmpty());
        assertFalse(((List<?>) demo.get("contacts")).isEmpty());
        verify(tenantRepo, never()).save(any(Tenant.class));
        verify(leadRepo, never()).save(any(Lead.class));
        verify(promotionRepo, never()).save(any(Promotion.class));
        verify(ingest, never()).ingestText(any(Tenant.class), anyString(), anyString(),
                anyString(), anyString());
        // Health untouched by previewing.
        Map<String, Object> out = service.state(tenant);
        assertEquals(Long.valueOf(0), out.get("contactCount"));
        assertEquals(Long.valueOf(0), out.get("knowledgeCount"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void checklistIsRealDataOnlyAndLinksOneHomeEach() {
        // Empty tenant: nothing done, nothing faked.
        Map<String, Object> out = service.state(tenant);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("checklist");
        assertEquals(5, rows.size());
        for (Map<String, Object> row : rows) {
            assertEquals(Boolean.FALSE, row.get("done"), String.valueOf(row.get("code")));
        }
        assertEquals("dashboard", rows.get(0).get("fixPage"));
        assertEquals("knowledge", rows.get(1).get("fixPage"));
        assertEquals("calendar", rows.get(2).get("fixPage"));
        assertEquals("chatbot", rows.get(3).get("fixPage"));
        assertEquals("onboarding", rows.get(4).get("fixPage"));
        // Template-only knowledge does not tick the import row.
        when(documentRepo.findByTenantId(7L)).thenReturn(Collections.singletonList(
                doc("onboarding-template-beauty", "READY")));
        rows = (List<Map<String, Object>>) service.state(tenant).get("checklist");
        assertEquals(Boolean.FALSE, rows.get(1).get("done"));
        // Real knowledge + tested tick their rows; go-live still not done.
        when(documentRepo.findByTenantId(7L)).thenReturn(Collections.singletonList(
                doc("price-list", "READY")));
        tenant.setOnboardingTestedAt(java.time.Instant.now());
        rows = (List<Map<String, Object>>) service.state(tenant).get("checklist");
        assertEquals(Boolean.TRUE, rows.get(1).get("done"));
        assertEquals(Boolean.TRUE, rows.get(3).get("done"));
        assertEquals(Boolean.FALSE, rows.get(4).get("done"));
    }

    @Test
    void wabaPermissionBlockedIsHonest() {
        assertTrue(WabaSetupService.isPermissionBlocked(
                "Template sync failed: (#100) Missing permission"));
        assertTrue(WabaSetupService.isPermissionBlocked(
                "WhatsApp permission denied for this account"));
        assertFalse(WabaSetupService.isPermissionBlocked(null));
        assertFalse(WabaSetupService.isPermissionBlocked("Template name already exists"));
    }

    @Test
    void missingScopesUnknownIsNotMissing() {
        assertEquals("", OnboardingService.missingScopes(null, new String[] {"pages_messaging"}));
        assertEquals("", OnboardingService.missingScopes("", new String[] {"pages_messaging"}));
        assertEquals("pages_messaging", OnboardingService.missingScopes(
                "public_profile", new String[] {"pages_messaging"}));
    }
}
