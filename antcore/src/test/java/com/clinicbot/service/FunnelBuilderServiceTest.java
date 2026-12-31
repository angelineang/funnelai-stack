package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.FunnelStep;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FunnelBuilderServiceTest {

    private TenantService tenantService;
    private TenantRepository tenants;
    private KnowledgeChunkRepository knowledge;
    private FunnelTrackingService tracking;
    private ChannelConnectService channels;
    private LlmChatService llm;
    private LeadRepository leads;
    private ChatLogRepository chatLogs;
    private FunnelEventRepository funnelEvents;
    private StrategyEvidenceService evidenceService;
    private FunnelBuilderService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        tenantService = mock(TenantService.class);
        tenants = mock(TenantRepository.class);
        knowledge = mock(KnowledgeChunkRepository.class);
        tracking = mock(FunnelTrackingService.class);
        channels = mock(ChannelConnectService.class);
        llm = mock(LlmChatService.class);
        leads = mock(LeadRepository.class);
        chatLogs = mock(ChatLogRepository.class);
        funnelEvents = mock(FunnelEventRepository.class);
        evidenceService = mock(StrategyEvidenceService.class);
        StrategyEvidenceService.Evidence evidence = new StrategyEvidenceService.Evidence();
        evidence.availableIds.add("seo");
        evidence.availableIds.add("funnel");
        evidence.promptSection = "SEO evidence: \"skin clinic jb\": 82 impressions, 3 clicks, position 8.0";
        Map<String, Object> seoSource = new HashMap<String, Object>();
        seoSource.put("id", "seo");
        seoSource.put("label", "SEO");
        seoSource.put("available", Boolean.TRUE);
        seoSource.put("hint", "");
        evidence.sources.add(seoSource);
        Map<String, Object> gbpSource = new HashMap<String, Object>();
        gbpSource.put("id", "gbp");
        gbpSource.put("label", "GBP");
        gbpSource.put("available", Boolean.FALSE);
        gbpSource.put("hint", "Google approval pending.");
        evidence.sources.add(gbpSource);
        when(evidenceService.build(any(Tenant.class))).thenReturn(evidence);
        service = new FunnelBuilderService(tenantService, tenants, knowledge, tracking, channels,
                new ObjectMapper(), llm, leads, chatLogs, funnelEvents, evidenceService);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setIndustryTemplate("beauty");
        when(tenantService.requireByCode("nuvo")).thenReturn(tenant);
        Map<String, Object> summary = new HashMap<String, Object>();
        Map<String, Long> counts = new HashMap<String, Long>();
        counts.put("AWARE", 8L);
        counts.put("ENGAGE", 3L);
        counts.put("INTEREST", 39L);
        counts.put("BOOKING", 28L);
        counts.put("CONVERTED", 2L);
        summary.put("counts", counts);
        when(tracking.summary(eq(7L), eq("en"))).thenReturn(summary);
        CompanyChannel fb = new CompanyChannel();
        fb.setPlatform("facebook");
        fb.setAccountName("Nuvo Clinic");
        fb.setAccessToken("tok");
        fb.setInsightsStatus("error");
        fb.setInsightsError("Facebook Page insights permission missing. Reconnect Facebook and grant read_insights.");
        when(channels.fresh(7L)).thenReturn(Collections.singletonList(fb));
        Lead converted = new Lead();
        converted.setId(11L);
        converted.setWaUser("60123456789");
        converted.setName("Aina Tan");
        converted.setPhone("60123456789");
        converted.setChannel("whatsapp");
        converted.setInterestTreatment("Hydrafacial");
        converted.setConverted(true);
        converted.setLoyaltyStamps(3);
        converted.setReferralSource("friend");
        when(leads.findByTenantIdOrderByLastMessageAtDesc(7L))
                .thenReturn(Collections.singletonList(converted));
        when(knowledge.findByTenantId(7L)).thenReturn(new ArrayList<com.clinicbot.domain.KnowledgeChunk>());
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> stage(Map<String, Object> view, String id) {
        for (Object row : (List<Object>) view.get("stages")) {
            Map<String, Object> map = (Map<String, Object>) row;
            if (id.equals(map.get("id"))) {
                return map;
            }
        }
        throw new AssertionError("missing stage " + id);
    }

    @Test
    void stageCountsAndInsightsErrorSurfaced() {
        Map<String, Object> view = service.view("nuvo");
        assertEquals(8L, stage(view, "TOFU").get("total"));
        assertEquals(42L, stage(view, "MOFU").get("total"));
        assertEquals(30L, stage(view, "BOFU").get("total"));
        assertEquals(2L, stage(view, "POST").get("total"));
        assertEquals(1L, stage(view, "ADVOCACY").get("total"));
        List<?> insights = (List<?>) view.get("channelInsights");
        assertEquals(1, insights.size());
        Map<?, ?> row = (Map<?, ?>) insights.get(0);
        assertEquals("error", row.get("status"));
        assertTrue(String.valueOf(row.get("error")).contains("read_insights"));
        assertEquals("", view.get("channelSource"));
    }

    @Test
    void aiStrategyGeneratedSavedAndTokensCounted() {
        AtomicReference<ChatLog> savedLog = new AtomicReference<ChatLog>();
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> {
            savedLog.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(llm.chatRoutedDifficulty(eq(tenant), any(String.class), any(String.class),
                eq(null), any(String.class), eq(null), eq(LlmChatService.DIFFICULTY_COMPLEX)))
                .thenReturn(new OpenAiClientService.LlmResult(
                        "Glow Week Awareness Push\nGoal: reach nearby women.\n- Post a reel.", 321)
                        .withRoute("gemini", "GENERAL"));
        AtomicReference<String> userPrompt = new AtomicReference<String>();
        when(llm.chatRoutedDifficulty(eq(tenant), any(String.class), any(String.class),
                eq(null), any(String.class), eq(null), eq(LlmChatService.DIFFICULTY_COMPLEX)))
                .thenAnswer(inv -> {
                    userPrompt.set(inv.getArgument(2));
                    return new OpenAiClientService.LlmResult(
                            "Glow Week Awareness Push\nGoal: reach nearby women.\n- Post a reel.", 321)
                            .withRoute("gemini", "GENERAL");
                });
        Map<String, Object> view = service.addStrategy("nuvo", "TOFU", "focus reels", "ai");
        assertTrue(userPrompt.get().contains("skin clinic jb"));
        assertTrue(userPrompt.get().contains("GBP (Google approval pending.)"));
        assertTrue(view.containsKey("strategySources"));
        List<?> strategies = (List<?>) view.get("strategies");
        assertEquals(1, strategies.size());
        Map<?, ?> row = (Map<?, ?>) strategies.get(0);
        assertEquals("AI", row.get("source"));
        assertEquals(java.util.Arrays.asList("seo", "funnel"), row.get("basedOn"));
        assertEquals("Glow Week Awareness Push", row.get("title"));
        assertTrue(String.valueOf(row.get("prompt")).contains("Post a reel"));
        assertEquals(321, savedLog.get().getTokensUsed());
        assertEquals("funnel_strategy", savedLog.get().getIntent());
        // edit + delete by id
        String id = String.valueOf(row.get("id"));
        Map<String, Object> edited = service.updateStrategy("nuvo", id, "New title", "New body");
        Map<?, ?> editedRow = (Map<?, ?>) ((List<?>) edited.get("strategies")).get(0);
        assertEquals("New title", editedRow.get("title"));
        Map<String, Object> deleted = service.deleteStrategy("nuvo", id);
        assertEquals(0, ((List<?>) deleted.get("strategies")).size());
    }

    @Test
    void aiFailureIsClearAndNothingSaved() {
        when(llm.chatRoutedDifficulty(eq(tenant), any(String.class), any(String.class),
                eq(null), any(String.class), eq(null), eq(LlmChatService.DIFFICULTY_COMPLEX)))
                .thenReturn(new OpenAiClientService.LlmResult("gemini chat failed: no key", 0, true));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.addStrategy("nuvo", "MOFU", "", "ai"));
        assertTrue(ex.getMessage().contains("AI generation failed"));
        assertTrue(tenant.getFunnelStrategies() == null || tenant.getFunnelStrategies().isEmpty());
    }

    @Test
    void staffNoteStillSavesVerbatim() {
        Map<String, Object> view = service.addStrategy("nuvo", "BOFU", "Call leads within 1 hour", "staff");
        Map<?, ?> row = (Map<?, ?>) ((List<?>) view.get("strategies")).get(0);
        assertEquals("STAFF", row.get("source"));
        assertEquals("Call leads within 1 hour", row.get("prompt"));
        verify(chatLogs, org.mockito.Mockito.never()).save(any(ChatLog.class));
    }

    @Test
    void insightsErrorMessageMapsPermission() {
        // Granted scopes prove read_insights missing -> exact Meta console steps.
        String missing = ChannelConnectService.insightsErrorMessage("facebook",
                "(#10) Application does not have permission for this action",
                "public_profile,pages_show_list");
        assertTrue(missing.contains("read_insights was not granted"));
        assertTrue(missing.contains("Manage everything on your Page"));
        assertTrue(missing.contains("Login for Business"));
        // Permission granted but Meta still errors -> report Meta error, never
        // loop the owner through reconnecting for a permission they granted.
        String granted = ChannelConnectService.insightsErrorMessage("facebook",
                "(#100) Invalid parameter metric", "public_profile,read_insights,pages_show_list");
        assertTrue(granted.contains("read_insights is granted"));
        assertTrue(granted.contains("(#100)"));
        // Unknown scopes + generic error -> raw error, not a guessed cause.
        String unknown = ChannelConnectService.insightsErrorMessage("facebook",
                "(#10) Application does not have permission for this action");
        assertTrue(unknown.contains("(#10)"));
        assertTrue(ChannelConnectService.insightsErrorMessage("instagram",
                "instagram_manage_insights required").contains("instagram_manage_insights"));
    }

    @Test
    void refreshInsightsForcesPullThenReturnsView() {
        when(channels.refreshInsights(7L)).thenReturn(Collections.<CompanyChannel>emptyList());
        Map<String, Object> view = service.refreshInsights("nuvo");
        verify(channels).refreshInsights(7L);
        assertTrue(view.containsKey("channelInsights"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void eventsPopOutListsPeopleMaskedAndSearchable() {
        FunnelEvent e1 = new FunnelEvent();
        e1.setId(1L);
        e1.setTenantId(7L);
        e1.setWaUser("60123456789");
        e1.setStep(FunnelStep.INTEREST);
        e1.setTreatment("Hydrafacial 900101-14-5678");
        e1.setCreatedAt(java.time.Instant.parse("2026-12-22T01:00:00Z"));
        FunnelEvent e2 = new FunnelEvent();
        e2.setId(2L);
        e2.setTenantId(7L);
        e2.setStep(FunnelStep.INTEREST);
        e2.setUtmSource("facebook");
        e2.setUtmCampaign("Dec promo");
        e2.setCreatedAt(java.time.Instant.parse("2026-12-22T02:00:00Z"));
        when(funnelEvents.findByTenantIdAndStepOrderByCreatedAtDesc(7L, FunnelStep.INTEREST))
                .thenReturn(java.util.Arrays.asList(e2, e1));

        Map<String, Object> out = service.events("nuvo", "INTEREST", "", 0, 20);
        assertEquals(2, out.get("total"));
        assertEquals("MOFU", out.get("stage"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("rows");
        assertEquals(Boolean.TRUE, rows.get(0).get("anonymous"));
        assertEquals("facebook", rows.get(0).get("channel"));
        assertEquals("Aina Tan", rows.get(1).get("name"));
        assertEquals("••••6789", rows.get(1).get("contactMasked"));
        assertTrue(!String.valueOf(rows.get(1).get("topic")).contains("900101"));
        assertEquals("60123456789", rows.get(1).get("leadKey"));

        Map<String, Object> found = service.events("nuvo", "INTEREST", "aina", 0, 20);
        assertEquals(1, found.get("total"));
        Map<String, Object> paged = service.events("nuvo", "INTEREST", "", 1, 5);
        assertEquals(0, ((List<?>) paged.get("rows")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void eventsPopOutLeadDerivedStepsAndBadStep() {
        Map<String, Object> stamps = service.events("nuvo", "STAMP_HOLDERS", "", 0, 20);
        assertEquals(1, stamps.get("total"));
        assertEquals("POST", stamps.get("stage"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) stamps.get("rows");
        assertEquals("3 stamps", rows.get(0).get("topic"));
        assertThrows(IllegalArgumentException.class,
                () -> service.events("nuvo", "NOPE", "", 0, 20));
    }

    @Test
    @SuppressWarnings("unchecked")
    void eventsPopOutCollapsesRepeatPersonTopic() {
        java.util.List<FunnelEvent> events = new ArrayList<FunnelEvent>();
        for (int i = 0; i < 5; i++) {
            FunnelEvent e = new FunnelEvent();
            e.setId((long) (10 - i));
            e.setTenantId(7L);
            e.setWaUser("60123456789");
            e.setStep(FunnelStep.INTEREST);
            e.setTreatment("General");
            e.setCreatedAt(java.time.Instant.parse("2026-12-22T0" + i + ":00:00Z"));
            events.add(e);
        }
        FunnelEvent other = new FunnelEvent();
        other.setId(20L);
        other.setTenantId(7L);
        other.setWaUser("60123456789");
        other.setStep(FunnelStep.INTEREST);
        other.setTreatment("Rejuran");
        other.setCreatedAt(java.time.Instant.parse("2026-12-22T06:00:00Z"));
        events.add(0, other);
        when(funnelEvents.findByTenantIdAndStepOrderByCreatedAtDesc(7L, FunnelStep.INTEREST))
                .thenReturn(events);
        Map<String, Object> out = service.events("nuvo", "INTEREST", "", 0, 20);
        // 5x General + 1x Rejuran from one person = 2 rows, latest kept first.
        assertEquals(2, out.get("total"));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("rows");
        assertEquals("Rejuran", rows.get(0).get("topic"));
        assertEquals("General", rows.get(1).get("topic"));
    }

    @Test
    void legacyStrategyWithoutCreatedAtIsBackfilledOnceAndPersisted() {
        tenant.setFunnelStrategies("[{\"id\":\"old1\",\"stage\":\"TOFU\",\"template\":\"beauty\","
                + "\"title\":\"Old strategy\",\"prompt\":\"Body\",\"source\":\"AI\"}]");
        Map<String, Object> view = service.view("nuvo");
        Map<?, ?> row = (Map<?, ?>) ((List<?>) view.get("strategies")).get(0);
        assertTrue(String.valueOf(row.get("createdAt")).length() > 0);
        assertEquals(Boolean.TRUE, row.get("createdAtBackfilled"));
        assertTrue(tenant.getFunnelStrategies().contains("createdAtBackfilled"));
        String stamped = tenant.getFunnelStrategies();
        service.view("nuvo");
        assertEquals(stamped, tenant.getFunnelStrategies());
    }

    @Test
    void cleanInsightsErrorHidesRawMetaDiagnostic() {
        String raw = "Some metrics could not sync ([viewsBreakdown, postInsights]): "
                + "Meta returned no organic/ads views breakdown (is_from_ads). "
                + "page v21.0/ period=day&breakdowns=is_from_ads -> data=1 "
                + "[name=page_media_view period=day values=62]";
        String clean = FunnelBuilderService.cleanInsightsError(raw);
        assertTrue(clean.contains("organic vs ads split"));
        assertTrue(!clean.contains("viewsBreakdown"));
        assertTrue(!clean.contains("page_media_view"));
        assertEquals("", FunnelBuilderService.cleanInsightsError(null));
        assertEquals("Reconnect granting read_insights.",
                FunnelBuilderService.cleanInsightsError("Reconnect granting read_insights."));
    }
}
