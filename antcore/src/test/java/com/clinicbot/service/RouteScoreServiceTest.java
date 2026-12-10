package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.RouteExample;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.repository.RouteExampleRepository;
import com.clinicbot.repository.RouteScoreRepository;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RouteScoreServiceTest {

    @Test
    void aThumbUpAddsOneGoodCountAndKeepsAnExample() {
        Harness h = harness(reply(9L, 3L, "openai", "GENERAL", null));
        when(h.openAi.embed("price?")).thenReturn(vector(1f));
        when(h.openAi.provider()).thenReturn("openai");
        when(h.examples.existsById(9L)).thenReturn(false);
        when(h.examples.findById(9L)).thenReturn(Optional.<RouteExample>empty());
        when(h.examples.save(any(RouteExample.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatLog saved = h.service.rate(tenant(3L, "Healthcare"), 9L, "up");

        assertEquals("up", saved.getRating());
        verify(h.scores).add("healthcare", "GENERAL", "openai", 1, 0);
        verify(h.examples).save(any(RouteExample.class));
        assertEquals(1, h.service.book().good("healthcare", "GENERAL", "openai"));
        assertEquals(0, h.service.book().bad("healthcare", "GENERAL", "openai"));
    }

    @Test
    void switchingDownMovesTheCountFromGoodToBad() {
        Harness h = harness(reply(9L, 3L, "openai", "GENERAL", "up"));
        RouteExample kept = example(9L, "healthcare", "openai", true);
        when(h.examples.findById(9L)).thenReturn(Optional.of(kept));
        when(h.examples.save(any(RouteExample.class))).thenAnswer(inv -> inv.getArgument(0));

        h.service.rate(tenant(3L, "healthcare"), 9L, "down", RouteScoreService.REASON_MODEL);

        verify(h.scores).add("healthcare", "GENERAL", "openai", -1, 1);
        verify(h.openAi, never()).embed(anyString());
    }

    @Test
    void aKnowledgeDownDoesNotMoveRouteScores() {
        Harness h = harness(reply(9L, 3L, "openai", "GENERAL", null));

        ChatLog saved = h.service.rate(tenant(3L, "healthcare"), 9L, "down", RouteScoreService.REASON_KNOWLEDGE);

        assertEquals("down", saved.getRating());
        assertEquals(RouteScoreService.REASON_KNOWLEDGE, saved.getRatingReason());
        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
        verify(h.examples, never()).save(any(RouteExample.class));
    }

    @Test
    void lowConfidenceDownDefaultsToKnowledgeAndDoesNotScore() {
        ChatLog bot = reply(9L, 3L, "openai", "GENERAL", null);
        bot.setLowConfidence(true);
        Harness h = harness(bot);

        ChatLog saved = h.service.rate(tenant(3L, "healthcare"), 9L, "down", null);

        assertEquals(RouteScoreService.REASON_KNOWLEDGE, saved.getRatingReason());
        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    void clearingAThumbRemovesTheCountAndTheExample() {
        ChatLog bot = reply(9L, 3L, "openai", "GENERAL", "down");
        bot.setRatingReason(RouteScoreService.REASON_MODEL);
        Harness h = harness(bot);
        when(h.examples.existsById(9L)).thenReturn(true);

        ChatLog saved = h.service.rate(tenant(3L, "healthcare"), 9L, "");

        assertNull(saved.getRating());
        assertNull(saved.getRatingReason());
        verify(h.scores).add("healthcare", "GENERAL", "openai", 0, -1);
        verify(h.examples).deleteById(9L);
        verify(h.openAi, never()).embed(anyString());
    }

    @Test
    void anotherCompanyCannotRateTheReply() {
        Harness h = harness(reply(9L, 3L, "openai", "GENERAL", null));
        assertThrows(IllegalArgumentException.class, () -> h.service.rate(tenant(99L, "healthcare"), 9L, "up"));
        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    void aStaffOrCacheReplyCannotBeRated() {
        ChatLog staff = reply(9L, 3L, null, null, null);
        Harness h = harness(staff);
        assertThrows(IllegalArgumentException.class, () -> h.service.rate(tenant(3L, "healthcare"), 9L, "up"));
        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    void theSameThumbAgainDoesNothing() {
        Harness h = harness(reply(9L, 3L, "openai", "GENERAL", "up"));
        h.service.rate(tenant(3L, "healthcare"), 9L, "up");
        verify(h.scores, never()).add(anyString(), anyString(), anyString(), anyInt(), anyInt());
    }

    private static float[] vector(float first) {
        float[] out = new float[PgVectorSql.DIMENSIONS];
        out[0] = first;
        return out;
    }

    private static Tenant tenant(long id, String industry) {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(id));
        tenant.setIndustryTemplate(industry);
        return tenant;
    }

    private static ChatLog reply(Long id, Long tenantId, String model, String stage, String rating) {
        ChatLog log = new ChatLog();
        log.setId(id);
        log.setTenantId(tenantId);
        log.setQuestion("price?");
        log.setReplyModel(model);
        log.setRouteStage(stage);
        log.setRating(rating);
        return log;
    }

    private static RouteExample example(Long id, String industry, String model, boolean good) {
        RouteExample example = new RouteExample();
        example.setChatLogId(id);
        example.setIndustry(industry);
        example.setModel(model);
        example.setGood(good);
        example.setEmbeddingJson(com.clinicbot.util.VectorUtils.toJson(vector(1f)));
        return example;
    }

    private static Harness harness(ChatLog reply) {
        RouteScoreRepository scores = mock(RouteScoreRepository.class);
        RouteExampleRepository examples = mock(RouteExampleRepository.class);
        ChatLogRepository chats = mock(ChatLogRepository.class);
        OpenAiClientService openAi = mock(OpenAiClientService.class);
        when(scores.counts()).thenReturn(Collections.<Object[]>emptyList());
        when(chats.findById(reply.getId())).thenReturn(Optional.of(reply));
        when(chats.save(any(ChatLog.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scores.add(anyString(), anyString(), anyString(), anyInt(), anyInt())).thenAnswer(inv -> {
            when(scores.counts()).thenReturn(Collections.<Object[]>singletonList(new Object[] {
                    inv.getArgument(0), inv.getArgument(1), inv.getArgument(2),
                    Integer.valueOf(Math.max(0, ((Integer) inv.getArgument(3)).intValue())),
                    Integer.valueOf(Math.max(0, ((Integer) inv.getArgument(4)).intValue()))
            }));
            return Integer.valueOf(1);
        });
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
