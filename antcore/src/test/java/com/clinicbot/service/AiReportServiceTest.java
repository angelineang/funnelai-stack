package com.clinicbot.service;

import com.clinicbot.domain.AiReport;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.AiReportRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class AiReportServiceTest {

    private final StrategyEvidenceService evidenceService = mock(StrategyEvidenceService.class);
    private final TokenUsageService tokenUsageService = mock(TokenUsageService.class);
    private final LlmChatService llmChatService = mock(LlmChatService.class);
    private final AiReportRepository reportRepository = mock(AiReportRepository.class);
    private final ChatLogRepository chatLogRepository = mock(ChatLogRepository.class);
    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final AiReportService service = new AiReportService(evidenceService, tokenUsageService,
            llmChatService, reportRepository, chatLogRepository, tenantRepository);

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("demo-clinic");
        t.setName("Demo Clinic");
        return t;
    }

    private StrategyEvidenceService.Evidence evidence(boolean withData) {
        StrategyEvidenceService.Evidence ev = new StrategyEvidenceService.Evidence();
        Map<String, Object> seo = new LinkedHashMap<String, Object>();
        seo.put("id", "seo");
        seo.put("label", "SEO");
        seo.put("available", withData);
        seo.put("hint", withData ? "" : "Connect Google Search Console in Analytics → SEO.");
        ev.sources.add(seo);
        if (withData) {
            ev.availableIds.add("seo");
            ev.promptSection = "SEO evidence:\n- Last 28 days: 30 clicks, 740 impressions";
        }
        return ev;
    }

    private void stubSave() {
        when(reportRepository.save(any(AiReport.class))).thenAnswer(invocation -> {
            AiReport report = invocation.getArgument(0);
            report.setId(11L);
            return report;
        });
    }

    @Test
    void emptyTenantGetsHonestNoDataReportWithoutLlmCall() {
        Tenant tenant = tenant();
        when(evidenceService.build(tenant)).thenReturn(evidence(false));
        when(tokenUsageService.usage(tenant, 30)).thenReturn(Collections.<String, Object>emptyMap());
        stubSave();

        Map<String, Object> out = service.generate(tenant, "en");

        assertEquals("No data to report yet", out.get("title"));
        assertTrue(String.valueOf(out.get("body")).contains("Connect Google Search Console"));
        assertEquals(0, out.get("tokensUsed"));
        verify(llmChatService, never()).chatRoutedDifficulty(any(), any(), any(), any(), any(), any(), any());
        verify(chatLogRepository, never()).save(any(ChatLog.class));
    }

    @Test
    void generateCitesEvidenceStoresReportAndRecordsAiReportIntent() {
        Tenant tenant = tenant();
        when(evidenceService.build(tenant)).thenReturn(evidence(true));
        Map<String, Object> total = new HashMap<String, Object>();
        total.put("replies", 114);
        total.put("tokens", 103131L);
        total.put("tokensPerReply", 904.7);
        total.put("cacheHitPercent", 0.9);
        total.put("estimatedCostRm", 1.54);
        Map<String, Object> usage = new HashMap<String, Object>();
        usage.put("total", total);
        when(tokenUsageService.usage(tenant, 30)).thenReturn(usage);
        when(llmChatService.chatRoutedDifficulty(eq(tenant), any(), any(), isNull(), eq("ai report"),
                isNull(), eq(LlmChatService.DIFFICULTY_COMPLEX)))
                .thenReturn(new OpenAiClientService.LlmResult(
                        "Search clicks holding at 30\n## Verdict\n30 clicks, 740 impressions.", 1234));
        stubSave();

        Map<String, Object> out = service.generate(tenant, "ms");

        assertEquals("Search clicks holding at 30", out.get("title"));
        assertEquals("ms", out.get("language"));
        assertEquals(1234, out.get("tokensUsed"));
        ArgumentCaptor<ChatLog> captor = ArgumentCaptor.forClass(ChatLog.class);
        verify(chatLogRepository).save(captor.capture());
        assertEquals("ai_report", captor.getValue().getIntent());
        assertEquals(1234, captor.getValue().getTokensUsed());
    }

    @Test
    void duplicateGenerateStoresSeparateReports() {
        Tenant tenant = tenant();
        when(evidenceService.build(tenant)).thenReturn(evidence(false));
        when(tokenUsageService.usage(tenant, 30)).thenReturn(Collections.<String, Object>emptyMap());
        stubSave();

        service.generate(tenant, "en");
        service.generate(tenant, "en");

        verify(reportRepository, org.mockito.Mockito.times(2)).save(any(AiReport.class));
    }

    @Test
    void deleteIsTenantScoped() {
        Tenant tenant = tenant();
        when(reportRepository.findByIdAndTenantId(99L, 7L)).thenReturn(Optional.<AiReport>empty());
        assertThrows(IllegalArgumentException.class, () -> service.delete(tenant, 99L));
        verify(reportRepository, never()).delete(any(AiReport.class));
    }

    @Test
    void languageNormalization() {
        assertEquals("ms", AiReportService.normalizeLanguage("bm"));
        assertEquals("zh", AiReportService.normalizeLanguage("ZH"));
        assertEquals("en", AiReportService.normalizeLanguage(null));
        assertEquals("en", AiReportService.normalizeLanguage("fr"));
    }
}
