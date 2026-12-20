package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MenuPriceQuoteTest {

    @Test
    void rejuranUsesTheSkinBoosterTrialOnTheNextChunk() {
        KnowledgeChunk named = chunk(160L, "pdf",
                "## Price\nFrom RM200\n## Medical Skin Boosters\n● Rejuran Healer\n● Rejuran i",
                Instant.parse("2026-12-20T18:16:18Z"));
        KnowledgeChunk price = chunk(161L, "pdf",
                "## Price\nFirst Trial from RM299",
                Instant.parse("2026-12-20T18:16:18Z"));
        KnowledgeChunk older = chunk(32L, "old",
                "Rejuran Healer. Listed price: first trial from RM299.",
                Instant.parse("2026-11-28T19:13:37Z"));

        assertEquals("Rejuran first trial from RM299.",
                MenuPriceQuote.reply("how much rejuran?", "General", Arrays.asList(price, named, older)));
    }

    @Test
    void vaguePriceAskUsesTheKnownTreatment() {
        KnowledgeChunk menu = chunk(32L, "old",
                "Rejuran Healer. Listed price: first trial from RM299.",
                Instant.parse("2026-11-28T19:13:37Z"));
        assertEquals("Rejuran first trial from RM299.",
                MenuPriceQuote.reply("How much is it?", "Rejuran", Arrays.asList(menu)));
        assertNull(MenuPriceQuote.reply("How much is it?", "General", Arrays.asList(menu)));
    }

    private static KnowledgeChunk chunk(Long id, String key, String content, Instant createdAt) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setId(id);
        chunk.setDocumentKey(key);
        chunk.setDocumentTitle(key);
        chunk.setContent(content);
        chunk.setCreatedAt(createdAt);
        return chunk;
    }
}
