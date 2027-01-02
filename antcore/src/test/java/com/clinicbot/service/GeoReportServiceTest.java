package com.clinicbot.service;

import com.clinicbot.domain.GeoCheck;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeoCheckRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GeoReportServiceTest {

    private final GeoCheckRepository geoRepo = mock(GeoCheckRepository.class);
    private final KnowledgeDocumentRepository knowledgeRepo = mock(KnowledgeDocumentRepository.class);
    private final GeoReportService service = new GeoReportService(geoRepo, knowledgeRepo);

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("demo");
        t.setName("Demo Clinic");
        return t;
    }

    private GeoCheck check(String engine, String query, boolean mentioned, boolean cited, Integer position) {
        GeoCheck c = new GeoCheck();
        c.setTenantId(7L);
        c.setEngine(engine);
        c.setQuery(query);
        c.setMentioned(mentioned);
        c.setCited(cited);
        c.setPosition(position);
        c.setCheckedAt(Instant.now());
        return c;
    }

    @Test
    void emptyReportHasNoScoreAndHonestNote() {
        when(geoRepo.findByTenantIdOrderByCheckedAtDesc(7L)).thenReturn(Collections.<GeoCheck>emptyList());
        Map<String, Object> report = service.report(tenant());
        assertEquals(Boolean.FALSE, report.get("hasData"));
        assertNull(report.get("visibilityScore"));
        assertTrue(String.valueOf(report.get("note")).contains("never invents"));
        assertTrue(((List<?>) report.get("recommendations")).size() >= 3);
        assertTrue(((List<?>) report.get("readiness")).size() >= 4);
    }

    @Test
    void scoreFromRecordedChecksOnly() {
        when(geoRepo.findByTenantIdOrderByCheckedAtDesc(7L)).thenReturn(Arrays.asList(
                check("CHATGPT", "best clinic KL", true, true, 1),
                check("GEMINI", "best clinic KL", true, false, 2),
                check("PERPLEXITY", "skin booster price", false, false, null),
                check("CHATGPT", "skin booster price", false, false, null)));
        Tenant t = tenant();
        t.setGeoQueries("best clinic KL\nskin booster price");
        Map<String, Object> report = service.report(t);
        // mention 50%*0.6 + citation 25%*0.3 + top3 50%*0.1 = 30+7.5+5 = 43 (rounded)
        assertEquals(43L, report.get("visibilityScore"));
        assertEquals(50L, report.get("mentionRate"));
        assertEquals(2, report.get("trackedQueries"));
        assertEquals(2, report.get("historicalQueries"));
        // Only engines with real checks; no duplicate Other 0/0 row.
        assertEquals(3, ((List<?>) report.get("byEngine")).size());
    }

    @Test
    void youComVariantsLabelledYouComAndCurrentCountCapsAtTen() {
        Tenant t = tenant();
        StringBuilder saved = new StringBuilder();
        for (int i = 0; i < 10; i++) saved.append("current query ").append(i).append("\n");
        t.setGeoQueries(saved.toString());
        java.util.List<GeoCheck> checks = new java.util.ArrayList<GeoCheck>();
        // Historical rows incl. engine spelling variants + reviews 2/2 preserved.
        checks.add(check("You.com", "Nuvo Clinic TTDI reviews", true, true, 1));
        checks.add(check("YOU_COM", "Nuvo Clinic TTDI reviews", true, false, 2));
        for (int i = 0; i < 13; i++) checks.add(check("CHATGPT", "old query " + i, false, false, null));
        when(geoRepo.findByTenantIdOrderByCheckedAtDesc(7L)).thenReturn(checks);
        Map<String, Object> report = service.report(t);
        assertEquals(10, report.get("trackedQueries"));
        assertEquals(14, report.get("historicalQueries"));
        assertEquals(15, report.get("totalChecks"));
        List<?> byEngine = (List<?>) report.get("byEngine");
        assertEquals(2, byEngine.size());
        Map<?, ?> youRow = (Map<?, ?>) byEngine.stream()
                .filter(r -> "YOUCOM".equals(((Map<?, ?>) r).get("engine"))).findFirst().orElse(null);
        assertTrue(youRow != null && Integer.valueOf(2).equals(youRow.get("checks"))
                && Integer.valueOf(2).equals(youRow.get("mentioned")));
        List<?> trend = (List<?>) report.get("trend");
        assertTrue(trend.stream().noneMatch(r -> "OTHER".equals(((Map<?, ?>) r).get("engine"))));
        Map<?, ?> reviews = ((List<?>) report.get("byQuery")).stream().map(r -> (Map<?, ?>) r)
                .filter(r -> "Nuvo Clinic TTDI reviews".equals(r.get("query"))).findFirst().orElse(null);
        assertTrue(reviews != null && Integer.valueOf(2).equals(reviews.get("mentioned"))
                && Integer.valueOf(2).equals(reviews.get("checks")));
        assertEquals(2, ((Map<?, ?>) report.get("youCom")).get("checks"));
    }

    @Test
    void addCheckNormalizesEngineAndRequiresQuery() {
        when(geoRepo.save(any(GeoCheck.class))).thenAnswer(invocation -> invocation.getArgument(0));
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("engine", "ChatGPT");
        body.put("query", "best clinic KL");
        body.put("mentioned", true);
        GeoCheck saved = service.addCheck(tenant(), body);
        assertEquals("CHATGPT", saved.getEngine());
        assertTrue(saved.isMentioned());

        Map<String, Object> bad = new HashMap<String, Object>();
        bad.put("engine", "GEMINI");
        assertThrows(IllegalArgumentException.class, () -> service.addCheck(tenant(), bad));
    }

    @Test
    void csvImportSkipsHeaderAndBadLines() {
        when(geoRepo.save(any(GeoCheck.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String csv = "engine,query,mentioned,cited,position,sourceUrl\n"
                + "CHATGPT,best clinic KL,yes,yes,1,https://example.com\n"
                + "Perplexity,skin booster,no,no,,\n"
                + "badline\n";
        Map<String, Object> result = service.importCsv(tenant(), csv);
        assertEquals(2, result.get("imported"));
        assertEquals(1, result.get("skipped"));
    }

    @Test
    void youComSectionCompetitorsRankCostAndOldRowsSafe() {
        GeoCheck you = check("YOUCOM", "best clinic KL", true, true, 2);
        you.setCompetitors("1:glow.example.com,3:shine.example.com");
        you.setCostRm(0.022d);
        GeoCheck you2 = check("YOUCOM", "skin booster KL", false, false, null);
        you2.setCompetitors("1:glow.example.com");
        you2.setCostRm(0.022d);
        // Old history row: no competitors/cost columns set.
        GeoCheck old = check("CHATGPT", "best clinic KL", true, false, 1);
        when(geoRepo.findByTenantIdOrderByCheckedAtDesc(7L))
                .thenReturn(Arrays.asList(you, you2, old));
        Map<String, Object> report = service.report(tenant());
        Map<?, ?> section = (Map<?, ?>) report.get("youCom");
        assertEquals(2, section.get("checks"));
        assertEquals(1, section.get("mentioned"));
        assertEquals(1, section.get("cited"));
        assertEquals(2, section.get("bestRank"));
        assertEquals(0.044d, ((Number) section.get("estCostRm")).doubleValue(), 0.0001d);
        List<?> competitors = (List<?>) section.get("competitors");
        assertEquals("glow.example.com", ((Map<?, ?>) competitors.get(0)).get("domain"));
        assertEquals(2, ((Map<?, ?>) competitors.get(0)).get("appearances"));
        assertTrue(String.valueOf(report.get("recommendations")).contains("glow.example.com"));
        assertEquals("YOUCOM", GeoReportService.normalizeEngine("You.com"));
    }
}
