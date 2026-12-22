package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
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
        service = new FunnelBuilderService(tenantService, tenants, knowledge, tracking, channels,
                new ObjectMapper(), llm, leads, chatLogs);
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
        Map<String, Object> view = service.addStrategy("nuvo", "TOFU", "focus reels", "ai");
        List<?> strategies = (List<?>) view.get("strategies");
        assertEquals(1, strategies.size());
        Map<?, ?> row = (Map<?, ?>) strategies.get(0);
        assertEquals("AI", row.get("source"));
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
}
