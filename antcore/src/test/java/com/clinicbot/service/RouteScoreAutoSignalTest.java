package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.repository.RouteExampleRepository;
import com.clinicbot.repository.RouteScoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RouteScoreAutoSignalTest {

    @Test
    void staffTakeoverAddsALossForTheLatestBotReply() {
        ChatLog bot = reply(8L, 3L, "openai", "GENERAL");
        Harness h = harness(bot);
        when(h.openAi.embed("price?")).thenReturn(vector());
        when(h.openAi.provider()).thenReturn("openai");
        when(h.examples.findById(8L)).thenReturn(Optional.empty());
        when(h.examples.save(any())).thenAnswer(inv -> inv.getArgument(0));

        h.service.recordStaffTakeover(tenant(3L, "healthcare"), "6011");

        verify(h.scores).add("healthcare", "GENERAL", "openai", 0, 1);
    }

    @Test
    void bookingWinAddsAGoodCountForTheLatestBotReply() {
        ChatLog bot = reply(8L, 3L, "claude", "TECHNICAL");
        Harness h = harness(bot);
        when(h.openAi.embed("price?")).thenReturn(vector());
        when(h.openAi.provider()).thenReturn("openai");
        when(h.examples.findById(8L)).thenReturn(Optional.empty());
        when(h.examples.save(any())).thenAnswer(inv -> inv.getArgument(0));

        h.service.recordBookingWin(tenant(3L, "healthcare"), "6011");

        verify(h.scores).add("healthcare", "TECHNICAL", "claude", 1, 0);
    }

    @Test
    void aCacheHitOrMissingStageIsNotAutoScored() {
        ChatLog cache = reply(8L, 3L, "openai", "GENERAL");
        cache.setCacheHit(true);
        Harness h = harness(cache);

        h.service.recordStaffTakeover(tenant(3L, "healthcare"), "6011");

        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    private static float[] vector() {
        float[] out = new float[PgVectorSql.DIMENSIONS];
        out[0] = 1f;
        return out;
    }

    private static Tenant tenant(long id, String industry) {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(id));
        tenant.setIndustryTemplate(industry);
        return tenant;
    }

    private static ChatLog reply(Long id, Long tenantId, String model, String stage) {
        ChatLog log = new ChatLog();
        log.setId(id);
        log.setTenantId(tenantId);
        log.setWaUser("6011");
        log.setQuestion("price?");
        log.setReplyModel(model);
        log.setRouteStage(stage);
        log.setCacheHit(false);
        return log;
    }

    private static Harness harness(ChatLog latest) {
        RouteScoreRepository scores = mock(RouteScoreRepository.class);
        RouteExampleRepository examples = mock(RouteExampleRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(scores.counts()).thenReturn(Collections.<Object[]>emptyList());
        when(chats.findByTenantIdAndWaUserAndReplyModelIsNotNullAndCacheHitFalseOrderByIdDesc(
                eq(latest.getTenantId()), eq("6011"), any(Pageable.class)))
                .thenReturn(Collections.singletonList(latest));
        when(scores.add(anyString(), anyString(), anyString(), anyInt(), anyInt())).thenReturn(1);
        return new Harness(new RouteScoreService(scores, examples, chats, openAi), scores, examples, openAi);
    }

    private static final class Harness {
        final RouteScoreService service;
        final RouteScoreRepository scores;
        final RouteExampleRepository examples;
        final OpenAiClientService openAi;

        Harness(RouteScoreService service, RouteScoreRepository scores,
                RouteExampleRepository examples, OpenAiClientService openAi) {
            this.service = service;
            this.scores = scores;
            this.examples = examples;
            this.openAi = openAi;
        }
    }
}
