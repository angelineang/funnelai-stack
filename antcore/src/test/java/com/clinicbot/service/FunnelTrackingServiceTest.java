package com.clinicbot.service;

import com.clinicbot.domain.FunnelStep;
import com.clinicbot.repository.FunnelEventRepository;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FunnelTrackingServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void summaryCountsUniquePeopleNotRawEvents() {
        FunnelEventRepository repo = mock(FunnelEventRepository.class);
        LocaleService locale = mock(LocaleService.class);
        List<Object[]> rows = Arrays.asList(
                new Object[]{FunnelStep.INTEREST, 4L, 0L},
                new Object[]{FunnelStep.AWARE, 0L, 8L},
                new Object[]{FunnelStep.ENGAGE, 3L, 1L});
        when(repo.countUniquePeopleByStep(7L)).thenReturn(rows);
        FunnelTrackingService service = new FunnelTrackingService(repo, locale);
        Map<String, Object> out = service.summary(7L, "en");
        Map<String, Long> counts = (Map<String, Long>) out.get("counts");
        assertEquals(4L, counts.get("INTEREST").longValue());
        assertEquals(8L, counts.get("AWARE").longValue());
        assertEquals(4L, counts.get("ENGAGE").longValue());
        assertEquals(0L, counts.get("CONVERTED").longValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void summaryEmptyWhenNoEvents() {
        FunnelEventRepository repo = mock(FunnelEventRepository.class);
        when(repo.countUniquePeopleByStep(7L)).thenReturn(Collections.<Object[]>emptyList());
        FunnelTrackingService service = new FunnelTrackingService(repo, mock(LocaleService.class));
        Map<String, Long> counts = (Map<String, Long>) service.summary(7L, "en").get("counts");
        assertEquals(0L, counts.get("INTEREST").longValue());
    }
}
