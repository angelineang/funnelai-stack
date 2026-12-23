package com.clinicbot.service;

import com.clinicbot.domain.SupportTicket;
import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    private static SupportTicket ticket(String status, String priority,
                                        Instant responseDue, Instant resolutionDue, Instant respondedAt) {
        SupportTicket ticket = new SupportTicket();
        ticket.setStatus(status);
        ticket.setPriority(priority);
        ticket.setFirstResponseDueAt(responseDue);
        ticket.setResolutionDueAt(resolutionDue);
        ticket.setFirstRespondedAt(respondedAt);
        return ticket;
    }

    @Test
    void attachmentValidationMimeSizeAndMagic() {
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3};
        String png64 = Base64.getEncoder().encodeToString(png);
        SupportService.ParsedAttachment ok =
                SupportService.validateAttachment("../shot.png", "image/png", png64);
        assertEquals("shot.png", ok.fileName);
        assertEquals(png.length, ok.bytes.length);
        // Disallowed mime.
        assertThrows(IllegalArgumentException.class, () ->
                SupportService.validateAttachment("x.exe", "application/x-msdownload", png64));
        // Mime spoof: executable bytes claiming to be a PNG.
        String exe64 = Base64.getEncoder().encodeToString(new byte[]{'M', 'Z', 1, 2});
        assertThrows(IllegalArgumentException.class, () ->
                SupportService.validateAttachment("shot.png", "image/png", exe64));
        // Not base64.
        assertThrows(IllegalArgumentException.class, () ->
                SupportService.validateAttachment("a.txt", "text/plain", "!!!not-base64!!!"));
        // Oversize (>5MB decoded) rejected.
        byte[] big = new byte[(int) SupportService.MAX_ATTACHMENT_BYTES + 1];
        big[0] = (byte) 0x89; big[1] = 0x50; big[2] = 0x4E; big[3] = 0x47;
        String big64 = Base64.getEncoder().encodeToString(big);
        assertThrows(IllegalArgumentException.class, () ->
                SupportService.validateAttachment("big.png", "image/png", big64));
        // Exactly at the cap is allowed.
        byte[] cap = new byte[(int) SupportService.MAX_ATTACHMENT_BYTES];
        cap[0] = (byte) 0x89; cap[1] = 0x50; cap[2] = 0x4E; cap[3] = 0x47;
        assertEquals(cap.length, SupportService.validateAttachment(
                "cap.png", "image/png", Base64.getEncoder().encodeToString(cap)).bytes.length);
    }

    @Test
    void attachmentTenantIsolation() {
        assertTrue(SupportService.canAccessAttachment(7L, 7L, false));
        assertFalse(SupportService.canAccessAttachment(7L, 8L, false));
        assertFalse(SupportService.canAccessAttachment(null, 8L, false));
        assertTrue(SupportService.canAccessAttachment(7L, 8L, true)); // superuser
    }

    @Test
    void slaEscalationBoundaryAndIdempotent() {
        Instant due = Instant.parse("2026-12-23T10:00:00Z");
        Instant resolutionDue = due.plus(48, ChronoUnit.HOURS);
        SupportTicket t = ticket(SupportTicket.OPEN, "normal", due, resolutionDue, null);
        // Exactly at the due instant: not breached yet.
        assertEquals(0, SupportService.escalationLevelFor(t, due));
        assertFalse(SupportService.applyEscalation(t, due));
        assertEquals("normal", t.getPriority());
        // One second past: response breach escalates normal -> high, once.
        Instant after = due.plusSeconds(1);
        assertTrue(SupportService.applyEscalation(t, after));
        assertEquals("high", t.getPriority());
        assertEquals(Boolean.TRUE, t.getEscalated());
        assertEquals(1, t.getEscalationLevel().intValue());
        // Idempotent at the same level.
        assertFalse(SupportService.applyEscalation(t, after.plus(1, ChronoUnit.HOURS)));
        assertEquals("high", t.getPriority());
        // Resolution breach is a second level: high -> urgent.
        assertTrue(SupportService.applyEscalation(t, resolutionDue.plusSeconds(1)));
        assertEquals("urgent", t.getPriority());
        assertEquals(2, t.getEscalationLevel().intValue());
        assertFalse(SupportService.applyEscalation(t, resolutionDue.plus(2, ChronoUnit.HOURS)));
        // Responded in time: no response escalation; resolved: never escalates.
        SupportTicket responded = ticket(SupportTicket.IN_PROGRESS, "low", due, resolutionDue, due);
        assertEquals(0, SupportService.escalationLevelFor(responded, due.plus(1, ChronoUnit.HOURS)));
        SupportTicket done = ticket(SupportTicket.RESOLVED, "low", due, resolutionDue, null);
        assertFalse(SupportService.applyEscalation(done, resolutionDue.plus(1, ChronoUnit.HOURS)));
        // Urgent cannot bump past urgent but still records the escalation.
        SupportTicket urgent = ticket(SupportTicket.OPEN, "urgent", due, resolutionDue, null);
        assertTrue(SupportService.applyEscalation(urgent, after));
        assertEquals("urgent", urgent.getPriority());
        assertEquals(Boolean.TRUE, urgent.getEscalated());
    }

    @Test
    void queueFiltersAndSuperuserGating() {
        Instant now = Instant.parse("2026-12-23T12:00:00Z");
        SupportTicket open = ticket(SupportTicket.OPEN, "normal",
                now.plus(2, ChronoUnit.HOURS), now.plus(48, ChronoUnit.HOURS), null);
        SupportTicket breached = ticket(SupportTicket.OPEN, "high",
                now.minus(1, ChronoUnit.HOURS), now.plus(48, ChronoUnit.HOURS), null);
        SupportTicket closed = ticket(SupportTicket.CLOSED, "high",
                now.minus(1, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), null);
        closed.setEscalated(Boolean.TRUE);
        assertTrue(SupportService.matchesQueueFilter(open, "open", now));
        assertFalse(SupportService.matchesQueueFilter(open, "breached", now));
        assertTrue(SupportService.matchesQueueFilter(breached, "breached", now));
        assertFalse(SupportService.matchesQueueFilter(closed, "open", now));
        assertFalse(SupportService.matchesQueueFilter(closed, "escalated", now));
        assertTrue(SupportService.matchesQueueFilter(closed, "all", now));
        // Non-superuser (company owner/admin) is refused before any data is read.
        SupportService service = new SupportService(null, null, null, null, null, null,
                null, null, null, null, null, null, null, null);
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        assertThrows(PortalForbiddenException.class, () -> service.adminQueue(tenant, false, "open"));
    }
}
