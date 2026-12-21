package com.clinicbot.service;

import com.clinicbot.domain.LearningDigest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LearningDigestRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class LearningDigestServiceTest {

    private Tenant tenant(long id, String code) {
        Tenant t = new Tenant();
        t.setId(id);
        t.setCode(code);
        t.setActive(true);
        return t;
    }

    private Map<String, Object> row(String source, String question, String createdAt) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("source", source);
        row.put("question", question);
        row.put("createdAt", createdAt);
        return row;
    }

    @Test
    public void liveDigestCountsAndMasksPii() {
        CorrectionLearningService learning = mock(CorrectionLearningService.class);
        LearningDigestRepository digests = mock(LearningDigestRepository.class);
        Tenant owner = tenant(1L, "demo");
        List<Map<String, Object>> queue = new ArrayList<Map<String, Object>>();
        queue.add(row("UNANSWERED", "Call me 012-345 6789 about parking?", "2026-12-19T01:00:00Z"));
        queue.add(row("UNANSWERED", "IC 990101-14-0000, any promo?", "2026-12-20T01:00:00Z"));
        queue.add(row("STAFF_REPLY", "Do you open Sunday?", "2026-12-21T01:00:00Z"));
        when(learning.reviewQueue(owner)).thenReturn(queue);
        when(digests.findByTenantIdAndDigestDate(1L, "2026-12-22")).thenReturn(Optional.empty());
        LearningDigestService service = new LearningDigestService(
                learning, digests, mock(TenantRepository.class));

        // 2026-12-21T16:30Z is already 2026-12-22 00:30 in Kuala Lumpur.
        Map<String, Object> digest = service.digestFor(owner, Instant.parse("2026-12-21T16:30:00Z"));

        assertEquals("2026-12-22", digest.get("date"));
        assertEquals("Asia/Kuala_Lumpur", digest.get("zone"));
        assertEquals(Boolean.FALSE, digest.get("snapshot"));
        assertEquals(3, digest.get("pendingCount"));
        assertEquals(2, digest.get("unansweredCount"));
        assertEquals(1, digest.get("correctionsCount"));
        assertEquals(2L, digest.get("oldestPendingAgeDays"));
        @SuppressWarnings("unchecked")
        List<String> top = (List<String>) digest.get("topQuestions");
        assertEquals(3, top.size());
        assertFalse(top.get(0).contains("012-345"));
        assertTrue(top.get(0).contains("[phone]"));
        assertFalse(top.get(1).contains("990101"));
        assertTrue(top.get(1).contains("[IC]"));
    }

    @Test
    public void snapshotIsTenantScopedAndReused() {
        CorrectionLearningService learning = mock(CorrectionLearningService.class);
        LearningDigestRepository digests = mock(LearningDigestRepository.class);
        Tenant owner = tenant(1L, "demo");
        Tenant other = tenant(2L, "other");
        when(learning.reviewQueue(owner)).thenReturn(new ArrayList<Map<String, Object>>());
        when(digests.findByTenantIdAndDigestDate(1L, "2026-12-22")).thenReturn(Optional.empty());
        when(digests.save(any(LearningDigest.class))).thenAnswer(inv -> inv.getArgument(0));
        LearningDigestService service = new LearningDigestService(
                learning, digests, mock(TenantRepository.class));

        LearningDigest saved = service.snapshot(owner, LocalDate.parse("2026-12-22"),
                Instant.parse("2026-12-22T01:00:00Z"));

        assertEquals(1L, saved.getTenantId());
        assertEquals(0, saved.getPendingCount());
        verify(learning).reviewQueue(owner);
        // Other tenant's queue is never read for this digest.
        org.mockito.Mockito.verify(learning, org.mockito.Mockito.never()).reviewQueue(other);
    }

    @Test
    public void scheduledDigestUsesMalaysiaDate() {
        // 01:00Z == 09:00 MYT; the cron zone pins generation to that wall time.
        Instant nineAmMyt = Instant.parse("2026-12-22T01:00:00Z");
        assertEquals(LocalDate.parse("2026-12-22"),
                nineAmMyt.atZone(LearningDigestService.ZONE).toLocalDate());
        assertEquals(9, nineAmMyt.atZone(LearningDigestService.ZONE).getHour());
    }
}
