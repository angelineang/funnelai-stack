package com.clinicbot.service;

import com.clinicbot.domain.QaCacheEntry;
import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TokenRoutingCacheTest {

    @Test
    public void cacheInvalidatesWhenKnowledgeOrPromoChanges() {
        QaCacheEntry entry = new QaCacheEntry();
        String before = RagServiceImpl.fingerprint(new long[]{10, 42}, new long[]{2, 7});
        entry.setKnowledgeVersion(before);
        assertTrue(RagServiceImpl.cacheVersionCurrent(entry, before));
        // Price/promo edit adds a promotion row -> fingerprint changes -> stale.
        String afterPromo = RagServiceImpl.fingerprint(new long[]{10, 42}, new long[]{3, 8});
        assertFalse(RagServiceImpl.cacheVersionCurrent(entry, afterPromo));
        String afterKnowledge = RagServiceImpl.fingerprint(new long[]{11, 43}, new long[]{2, 7});
        assertFalse(RagServiceImpl.cacheVersionCurrent(entry, afterKnowledge));
        entry.setKnowledgeVersion(null);
        assertFalse(RagServiceImpl.cacheVersionCurrent(entry, before));
    }

    @Test
    public void difficultyOrderingCheapVsStrongPinnedFirst() {
        List<String> engines = Arrays.asList("claude", "gemini", "openai");
        List<String> cheap = Arrays.asList("gemini", "deepseek", "openai", "claude");
        List<String> strong = Arrays.asList("claude", "openai", "gemini");
        assertEquals(Arrays.asList("gemini", "openai", "claude"),
                LlmChatService.orderByDifficulty(engines, LlmChatService.DIFFICULTY_SIMPLE, cheap, strong, null));
        assertEquals(Arrays.asList("claude", "openai", "gemini"),
                LlmChatService.orderByDifficulty(engines, LlmChatService.DIFFICULTY_COMPLEX, cheap, strong, null));
        assertEquals(Arrays.asList("claude", "gemini", "openai"),
                LlmChatService.orderByDifficulty(engines, LlmChatService.DIFFICULTY_SIMPLE, cheap, strong, "claude"));
        assertEquals(Arrays.asList("gemini"),
                LlmChatService.orderByDifficulty(Arrays.asList("gemini"),
                        LlmChatService.DIFFICULTY_SIMPLE, cheap, strong, null));
    }

    @Test
    public void simpleGeneralRoutesCheapComplexStaysStrong() {
        assertEquals(LlmChatService.DIFFICULTY_SIMPLE,
                RagServiceImpl.difficultyOf("general", "what is skin booster", "neutral", null));
        assertEquals(LlmChatService.DIFFICULTY_SIMPLE,
                RagServiceImpl.difficultyOf("hours", "open today", "neutral", Collections.emptyList()));
        assertEquals(LlmChatService.DIFFICULTY_COMPLEX,
                RagServiceImpl.difficultyOf("general", "compare skin booster and rejuran, which is better", "neutral", null));
        assertEquals(LlmChatService.DIFFICULTY_COMPLEX,
                RagServiceImpl.difficultyOf("price", "how much", "neutral", Collections.emptyList()));
        assertEquals(LlmChatService.DIFFICULTY_COMPLEX,
                RagServiceImpl.difficultyOf("complaint", "terrible refund", "angry", null));
    }

    @Test
    public void chunkCapKeepsPriceLines() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            sb.append("Filler line number ").append(i).append(" with some text here\n");
        }
        sb.append("Facial treatment RM128\n");
        String capped = RagChunkTrimmer.capKeepingPriceLines(sb.toString(), 300);
        assertTrue(capped.length() <= 300);
        assertTrue(capped.contains("RM128"));
    }
}

