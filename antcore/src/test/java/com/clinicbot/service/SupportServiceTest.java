package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportServiceTest {

    @Test
    void slaTargetsTightenByPlanAndPriority() {
        assertEquals(0.5, SupportService.responseHours("canopy", "urgent"), 0.001);
        assertEquals(4.0, SupportService.responseHours("sprout", "urgent"), 0.001);
        assertEquals(24.0, SupportService.responseHours("sprout", "normal"), 0.001);
        assertEquals(48.0, SupportService.responseHours("free", "normal"), 0.001);
        assertTrue(SupportService.resolutionHours("grove", "high")
                < SupportService.resolutionHours("sprout", "high"));
        // Unknown plan/priority fall back to sprout/normal, never crash.
        assertEquals(24.0, SupportService.responseHours("bogus", "bogus"), 0.001);
    }

    @Test
    void slaStateMetBreachedAtRisk() {
        Instant now = Instant.parse("2026-12-23T00:00:00Z");
        assertEquals("met", SupportService.slaState(now, now.plus(2, ChronoUnit.HOURS), now).get("state"));
        assertEquals("breached", SupportService.slaState(null, now.minus(1, ChronoUnit.HOURS), now).get("state"));
        assertEquals("breached", SupportService.slaState(now, now.minus(1, ChronoUnit.HOURS), now).get("state"));
        assertEquals("at_risk", SupportService.slaState(null, now.plus(30, ChronoUnit.MINUTES), now).get("state"));
        assertEquals("on_track", SupportService.slaState(null, now.plus(10, ChronoUnit.HOURS), now).get("state"));
    }

    @Test
    void csvEscapesAndBlocksFormulaInjection() {
        assertEquals("\"a,\"\"b\"\"\"", SupportService.csvCell("a,\"b\""));
        assertEquals("'=SUM(A1:A2)", SupportService.csvCell("=SUM(A1:A2)"));
        assertEquals("'+60123456789", SupportService.csvCell("+60123456789"));
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("name", "Aisha, B");
        row.put("note", "line1\nline2");
        String csv = SupportService.toCsv(Arrays.asList(row));
        assertTrue(csv.startsWith("name,note\r\n"), csv);
        assertTrue(csv.contains("\"Aisha, B\""), csv);
        assertEquals("", SupportService.toCsv(Arrays.<Map<String, Object>>asList()));
    }

    @Test
    void uptimeNeverInvented() {
        assertNull(StatusService.uptimePct(0, 0));
        assertEquals(99.5, StatusService.uptimePct(199, 200), 0.001);
        assertEquals(0.0, StatusService.uptimePct(0, 10), 0.001);
    }
}
