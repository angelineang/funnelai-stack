package com.clinicbot.service;

import com.clinicbot.domain.CannedReply;
import com.clinicbot.domain.InboxAssignmentAudit;
import com.clinicbot.domain.InboxPresence;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CannedReplyRepository;
import com.clinicbot.repository.InboxAssignmentAuditRepository;
import com.clinicbot.repository.InboxPresenceRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class TeamInboxServiceTest {

    private final LeadRepository leadRepo = Mockito.mock(LeadRepository.class);
    private final PortalUserRepository userRepo = Mockito.mock(PortalUserRepository.class);
    private final TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
    private final CannedReplyRepository cannedRepo = Mockito.mock(CannedReplyRepository.class);
    private final InboxAssignmentAuditRepository auditRepo =
            Mockito.mock(InboxAssignmentAuditRepository.class);
    private final InboxPresenceRepository presenceRepo = Mockito.mock(InboxPresenceRepository.class);
    private final TeamInboxService service = new TeamInboxService(
            leadRepo, userRepo, tenantRepo, cannedRepo, auditRepo, presenceRepo);
    private final List<InboxAssignmentAudit> audits = new ArrayList<InboxAssignmentAudit>();

    private Tenant tenant(long id) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setCode("t" + id);
        tenant.setName("Tenant " + id);
        return tenant;
    }

    private PortalUser user(long id, Tenant tenant, String name) {
        PortalUser user = new PortalUser();
        user.setId(id);
        user.setTenant(tenant);
        user.setDisplayName(name);
        user.setEmail(name.toLowerCase() + "@example.com");
        user.setActive(true);
        return user;
    }

    private Lead lead(long id, long tenantId, String waUser) {
        Lead lead = new Lead();
        lead.setId(id);
        lead.setTenantId(tenantId);
        lead.setWaUser(waUser);
        lead.setCreatedAt(Instant.parse("2027-01-01T00:00:00Z"));
        lead.setLastMessageAt(Instant.parse("2027-01-01T01:00:00Z"));
        return lead;
    }

    private void captureAudits() {
        when(auditRepo.save(any(InboxAssignmentAudit.class))).thenAnswer(invocation -> {
            InboxAssignmentAudit row = invocation.getArgument(0);
            audits.add(row);
            return row;
        });
        when(leadRepo.save(any(Lead.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void assignReassignUnassignWithAuditAndDuplicateNoOp() {
        Tenant tenant = tenant(1L);
        PortalUser actor = user(10L, tenant, "Owner");
        PortalUser aisha = user(11L, tenant, "Aisha");
        PortalUser ben = user(12L, tenant, "Ben");
        Lead lead = lead(100L, 1L, "60123456789");
        captureAudits();
        when(leadRepo.findByTenantIdAndWaUser(1L, "60123456789")).thenReturn(Optional.of(lead));
        when(userRepo.findById(11L)).thenReturn(Optional.of(aisha));
        when(userRepo.findById(12L)).thenReturn(Optional.of(ben));
        when(userRepo.findByTenant_Id(1L)).thenReturn(Arrays.asList(actor, aisha, ben));
        when(auditRepo.findByTenantIdAndWaUserOrderByCreatedAtDesc(eq(1L), any()))
                .thenReturn(Collections.<InboxAssignmentAudit>emptyList());

        Map<String, Object> first = service.assign(tenant, actor, "60123456789", 11L);
        assertEquals(Boolean.TRUE, first.get("changed"));
        assertEquals(11L, lead.getAssignedUserId());

        // Duplicate assign to the same person: no change, no second audit row.
        Map<String, Object> duplicate = service.assign(tenant, actor, "60123456789", 11L);
        assertEquals(Boolean.FALSE, duplicate.get("changed"));
        assertEquals(1, audits.size());
        assertEquals(InboxAssignmentAudit.ASSIGN, audits.get(0).getAction());
        assertEquals("Aisha", audits.get(0).getToUserName());
        assertEquals("Owner", audits.get(0).getActorName());

        service.assign(tenant, actor, "60123456789", 12L);
        assertEquals(InboxAssignmentAudit.REASSIGN, audits.get(1).getAction());
        assertEquals("Aisha", audits.get(1).getFromUserName());
        assertEquals("Ben", audits.get(1).getToUserName());

        service.assign(tenant, actor, "60123456789", null);
        assertEquals(InboxAssignmentAudit.UNASSIGN, audits.get(2).getAction());
        assertNull(lead.getAssignedUserId());
        assertNull(lead.getAssignedAt());
    }

    @Test
    void assignRejectsOtherTenantStaffAndUnknownChat() {
        Tenant tenant = tenant(1L);
        Tenant other = tenant(2L);
        PortalUser actor = user(10L, tenant, "Owner");
        PortalUser outsider = user(21L, other, "Outsider");
        Lead lead = lead(100L, 1L, "60123456789");
        when(leadRepo.findByTenantIdAndWaUser(1L, "60123456789")).thenReturn(Optional.of(lead));
        when(leadRepo.findByTenantIdAndWaUser(1L, "missing")).thenReturn(Optional.empty());
        when(userRepo.findById(21L)).thenReturn(Optional.of(outsider));
        assertThrows(IllegalArgumentException.class,
                () -> service.assign(tenant, actor, "60123456789", 21L));
        assertThrows(IllegalArgumentException.class,
                () -> service.assign(tenant, actor, "missing", 10L));
        assertNull(lead.getAssignedUserId());
    }

    @Test
    void mergedCustomerSiblingsMoveTogether() {
        Tenant tenant = tenant(1L);
        PortalUser actor = user(10L, tenant, "Owner");
        PortalUser aisha = user(11L, tenant, "Aisha");
        Lead wa = lead(100L, 1L, "60123456789");
        wa.setCustomerId(55L);
        Lead fb = lead(101L, 1L, "psid-1");
        fb.setCustomerId(55L);
        captureAudits();
        when(leadRepo.findByTenantIdAndWaUser(1L, "60123456789")).thenReturn(Optional.of(wa));
        when(leadRepo.findByTenantIdAndCustomerId(1L, 55L)).thenReturn(Arrays.asList(wa, fb));
        when(userRepo.findById(11L)).thenReturn(Optional.of(aisha));
        when(userRepo.findByTenant_Id(1L)).thenReturn(Arrays.asList(actor, aisha));
        when(auditRepo.findByTenantIdAndWaUserOrderByCreatedAtDesc(eq(1L), any()))
                .thenReturn(Collections.<InboxAssignmentAudit>emptyList());
        service.assign(tenant, actor, "60123456789", 11L);
        assertEquals(11L, wa.getAssignedUserId());
        assertEquals(11L, fb.getAssignedUserId());
        assertEquals(2, audits.size());
    }

    @Test
    void cannedValidationDuplicateShortcutTenantScopeAndFallback() {
        Tenant tenant = tenant(1L);
        PortalUser actor = user(10L, tenant, "Owner");
        List<CannedReply> store = new ArrayList<CannedReply>();
        when(cannedRepo.findByTenantIdOrderByTitleAsc(1L)).thenAnswer(invocation -> store);
        when(cannedRepo.save(any(CannedReply.class))).thenAnswer(invocation -> {
            CannedReply row = invocation.getArgument(0);
            if (row.getId() == null) {
                row.setId(Long.valueOf(store.size() + 1L));
                store.add(row);
            }
            return row;
        });

        Map<String, Object> empty = new HashMap<String, Object>();
        empty.put("title", "Empty");
        assertThrows(IllegalArgumentException.class,
                () -> service.saveCanned(tenant, actor, null, empty));

        Map<String, Object> body = new HashMap<String, Object>();
        body.put("title", "Thanks");
        body.put("shortcut", "/Thanks");
        body.put("bodyEn", "Thank you!");
        body.put("bodyMs", "Terima kasih!");
        Map<String, Object> saved = service.saveCanned(tenant, actor, null, body);
        assertEquals("thanks", saved.get("shortcut"));

        Map<String, Object> duplicate = new HashMap<String, Object>(body);
        duplicate.put("title", "Thanks again");
        assertThrows(IllegalArgumentException.class,
                () -> service.saveCanned(tenant, actor, null, duplicate));

        // Another tenant's row id is not found here.
        when(cannedRepo.findByIdAndTenantId(99L, 1L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> service.saveCanned(tenant, actor, 99L, body));

        CannedReply row = store.get(0);
        assertEquals("Terima kasih!", TeamInboxService.cannedBody(row, "ms"));
        // ZH body missing: honest fallback to EN, never blank.
        assertEquals("Thank you!", TeamInboxService.cannedBody(row, "zh"));

        // Seed is idempotent by shortcut.
        service.seedCanned(tenant, actor);
        int afterFirstSeed = store.size();
        service.seedCanned(tenant, actor);
        assertEquals(afterFirstSeed, store.size());
        // 'thanks' already existed, so seed adds the other three starters.
        assertEquals(4, afterFirstSeed);
    }

    @Test
    void slaStatesAndOldRows() {
        Instant start = Instant.parse("2027-01-02T00:00:00Z");
        assertEquals("none", TeamInboxService.slaState(null, 15, start));
        assertEquals("ok", TeamInboxService.slaState(start, 15, start.plusSeconds(60)));
        assertEquals("warning", TeamInboxService.slaState(start, 15, start.plusSeconds(11 * 60)));
        assertEquals("breached", TeamInboxService.slaState(start, 15, start.plusSeconds(15 * 60)));

        // Old lead, never handed over: no clock even though it is old.
        Lead old = lead(1L, 1L, "60123456789");
        assertNull(TeamInboxService.waitingSince(old));
        // Handover waiting.
        old.setHandover(Boolean.TRUE);
        old.setHandoverAt(start);
        assertEquals(start, TeamInboxService.waitingSince(old));
        // Responded in this episode: clock stops.
        old.setFirstStaffResponseAt(start.plusSeconds(300));
        assertNull(TeamInboxService.waitingSince(old));
        // New handover episode after that response: clock runs again.
        Instant later = start.plusSeconds(3600);
        old.setHandoverAt(later);
        assertEquals(later, TeamInboxService.waitingSince(old));
        // Default target on old tenant rows.
        assertEquals(15, TeamInboxService.slaTargetMinutes(tenant(1L)));
    }

    @Test
    void firstResponseRecordedOnceAndReportPerStaff() {
        Tenant tenant = tenant(1L);
        PortalUser aisha = user(11L, tenant, "Aisha");
        Lead lead = lead(100L, 1L, "60123456789");
        lead.setHandover(Boolean.TRUE);
        Instant start = Instant.parse("2027-01-02T00:00:00Z");
        lead.setHandoverAt(start);
        captureAudits();
        when(leadRepo.findByTenantIdAndWaUser(1L, "60123456789")).thenReturn(Optional.of(lead));

        // 20 minutes against a 15-minute target: breached.
        service.recordFirstResponse(tenant, "60123456789", aisha, start, start.plusSeconds(20 * 60));
        assertEquals(1, audits.size());
        assertEquals(Long.valueOf(20 * 60), audits.get(0).getResponseSeconds());
        assertEquals(Boolean.TRUE, audits.get(0).getSlaBreached());
        // Duplicate/second reply in the same episode writes nothing.
        service.recordFirstResponse(tenant, "60123456789", aisha, start, start.plusSeconds(21 * 60));
        assertEquals(1, audits.size());

        // Report aggregates the audit rows per staff.
        InboxAssignmentAudit within = new InboxAssignmentAudit();
        within.setActorUserId(11L);
        within.setActorName("Aisha");
        within.setResponseSeconds(Long.valueOf(5 * 60));
        within.setSlaBreached(Boolean.FALSE);
        within.setCreatedAt(start.plusSeconds(3600));
        when(auditRepo.findByTenantIdAndActionAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(1L), eq(InboxAssignmentAudit.FIRST_RESPONSE), any(Instant.class)))
                .thenReturn(Arrays.asList(audits.get(0), within));
        List<Map<String, Object>> report = service.report(1L,
                Collections.singletonList(aisha), Collections.<Long, Long>emptyMap(),
                start.plusSeconds(7200));
        assertEquals(1, report.size());
        assertEquals(Long.valueOf(2), report.get(0).get("firstResponses30d"));
        assertEquals(12.5, ((Number) report.get(0).get("avgFirstResponseMinutes")).doubleValue(), 0.01);
        assertEquals(Long.valueOf(50), report.get(0).get("withinSlaPct"));
        assertEquals(Long.valueOf(1), report.get(0).get("breached30d"));
    }

    @Test
    void presenceExpiryAndCollisionOthersOnly() {
        Instant now = Instant.parse("2027-01-02T00:00:00Z");
        InboxPresence live = new InboxPresence();
        live.setExpiresAt(now.plusSeconds(30));
        InboxPresence expired = new InboxPresence();
        expired.setExpiresAt(now.minusSeconds(1));
        assertTrue(TeamInboxService.presenceLive(live, now));
        assertFalse(TeamInboxService.presenceLive(expired, now));
        assertEquals(45L, TeamInboxService.presenceTtlSeconds("viewing"));
        assertEquals(12L, TeamInboxService.presenceTtlSeconds("typing"));

        Tenant tenant = tenant(1L);
        PortalUser me = user(10L, tenant, "Me");
        InboxPresence other = new InboxPresence();
        other.setTenantId(1L);
        other.setWaUser("60123456789");
        other.setUserId(11L);
        other.setUserName("Aisha");
        other.setState(InboxPresence.TYPING);
        other.setExpiresAt(Instant.now().plusSeconds(10));
        InboxPresence mine = new InboxPresence();
        mine.setTenantId(1L);
        mine.setWaUser("60123456789");
        mine.setUserId(10L);
        mine.setUserName("Me");
        mine.setState(InboxPresence.VIEWING);
        mine.setExpiresAt(Instant.now().plusSeconds(40));
        when(presenceRepo.findByTenantIdAndWaUserAndUserId(1L, "60123456789", 10L))
                .thenReturn(Optional.empty());
        when(presenceRepo.save(any(InboxPresence.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(presenceRepo.findByTenantIdAndWaUserAndExpiresAtAfter(eq(1L), eq("60123456789"), any(Instant.class)))
                .thenReturn(Arrays.asList(other, mine));
        List<Map<String, Object>> others = service.heartbeat(tenant, me, "60123456789", "viewing");
        assertEquals(1, others.size());
        assertEquals("Aisha", others.get(0).get("name"));
        assertEquals("typing", others.get(0).get("state"));
    }

    @Test
    void overviewEmptyTenant() {
        Tenant tenant = tenant(1L);
        PortalUser me = user(10L, tenant, "Owner");
        when(userRepo.findByTenant_Id(1L)).thenReturn(Collections.singletonList(me));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Collections.<Lead>emptyList());
        when(cannedRepo.findByTenantIdOrderByTitleAsc(1L))
                .thenReturn(Collections.<CannedReply>emptyList());
        when(presenceRepo.findByTenantIdAndExpiresAtAfter(eq(1L), any(Instant.class)))
                .thenReturn(Collections.<InboxPresence>emptyList());
        when(auditRepo.findByTenantIdAndActionAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(1L), eq(InboxAssignmentAudit.FIRST_RESPONSE), any(Instant.class)))
                .thenReturn(Collections.<InboxAssignmentAudit>emptyList());
        Map<String, Object> out = service.overview(tenant, me);
        Map<?, ?> counts = (Map<?, ?>) out.get("counts");
        assertEquals(Long.valueOf(0), counts.get("mine"));
        assertEquals(Long.valueOf(0), counts.get("unassigned"));
        assertEquals(Integer.valueOf(15), out.get("slaTargetMinutes"));
        assertTrue(((List<?>) out.get("canned")).isEmpty());
        assertEquals(1, ((List<?>) out.get("report")).size());
    }

    @Test
    void overviewCountsMineUnassignedAndSla() {
        Tenant tenant = tenant(1L);
        PortalUser me = user(10L, tenant, "Owner");
        PortalUser aisha = user(11L, tenant, "Aisha");
        Lead mineLead = lead(1L, 1L, "60111111111");
        mineLead.setAssignedUserId(10L);
        Lead unassignedLead = lead(2L, 1L, "60222222222");
        unassignedLead.setHandover(Boolean.TRUE);
        unassignedLead.setHandoverAt(Instant.now().minusSeconds(3600));
        Lead hersLead = lead(3L, 1L, "60333333333");
        hersLead.setAssignedUserId(11L);
        when(userRepo.findByTenant_Id(1L)).thenReturn(Arrays.asList(me, aisha));
        when(leadRepo.findByTenantIdOrderByLastMessageAtDesc(1L))
                .thenReturn(Arrays.asList(mineLead, unassignedLead, hersLead));
        when(cannedRepo.findByTenantIdOrderByTitleAsc(1L))
                .thenReturn(Collections.<CannedReply>emptyList());
        when(presenceRepo.findByTenantIdAndExpiresAtAfter(eq(1L), any(Instant.class)))
                .thenReturn(Collections.<InboxPresence>emptyList());
        when(auditRepo.findByTenantIdAndActionAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(1L), eq(InboxAssignmentAudit.FIRST_RESPONSE), any(Instant.class)))
                .thenReturn(Collections.<InboxAssignmentAudit>emptyList());
        Map<String, Object> out = service.overview(tenant, me);
        Map<?, ?> counts = (Map<?, ?>) out.get("counts");
        assertEquals(Long.valueOf(1), counts.get("mine"));
        assertEquals(Long.valueOf(1), counts.get("unassigned"));
        assertEquals(Long.valueOf(2), counts.get("assigned"));
        assertEquals(Long.valueOf(1), counts.get("slaBreached"));
        Map<?, ?> assignments = (Map<?, ?>) out.get("assignments");
        assertTrue(assignments.containsKey("60111111111"));
        assertTrue(assignments.containsKey("60222222222"));
        // History is tenant-scoped by repository query shape.
        when(auditRepo.findByTenantIdAndWaUserOrderByCreatedAtDesc(anyLong(), any()))
                .thenReturn(Collections.<InboxAssignmentAudit>emptyList());
        assertTrue(service.history(2L, "60111111111").isEmpty());
    }
}
