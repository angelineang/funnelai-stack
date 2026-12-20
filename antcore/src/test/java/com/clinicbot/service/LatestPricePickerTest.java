package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Promotion;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LatestPricePickerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Test
    void newestUploadWinsWhenTwoChunksNameAPriceForTheSameItem() {
        KnowledgeChunk older = chunk("old-menu", "menu-old.pdf", "Botox RM200", Instant.parse("2026-01-01T00:00:00Z"));
        KnowledgeChunk newer = chunk("new-menu", "menu-new.pdf", "Botox RM280", Instant.parse("2026-12-01T00:00:00Z"));
        RagPassage retrievedOld = passage(older);

        List<RagPassage> chosen = LatestPricePicker.apply(
                "How much is Botox?",
                Collections.singletonList(retrievedOld),
                Arrays.asList(newer, older),
                Collections.<Promotion>emptyList(),
                TODAY);

        assertEquals(1, pricePassages(chosen).size());
        assertTrue(joined(chosen).contains("Botox RM280"));
        assertFalse(joined(chosen).contains("Botox RM200"));
    }

    @Test
    void activePromoPriceWinsOverTheDocumentPrice() {
        KnowledgeChunk menu = chunk("menu", "menu.pdf", "Botox RM280", Instant.parse("2026-12-01T00:00:00Z"));
        Promotion promo = promo("Botox weekend", "Botox RM199", true, TODAY.minusDays(1), TODAY.plusDays(2));

        List<RagPassage> chosen = LatestPricePicker.apply(
                "How much is Botox?",
                Collections.singletonList(passage(menu)),
                Collections.singletonList(menu),
                Collections.singletonList(promo),
                TODAY);

        assertTrue(joined(chosen).contains("Botox RM199"));
        assertFalse(joined(chosen).contains("Botox RM280"));
        assertEquals("promotion", chosen.get(0).getSource());
    }

    @Test
    void promoWithoutAStoredPriceDoesNotReplaceTheDocumentPrice() {
        KnowledgeChunk menu = chunk("menu", "menu.pdf", "Botox RM280", Instant.parse("2026-12-01T00:00:00Z"));
        Promotion promo = promo("Botox weekend", "Ask the front desk", true, TODAY.minusDays(1), TODAY.plusDays(2));

        List<RagPassage> chosen = LatestPricePicker.apply(
                "How much is Botox?",
                Collections.singletonList(passage(menu)),
                Collections.singletonList(menu),
                Collections.singletonList(promo),
                TODAY);

        assertTrue(joined(chosen).contains("Botox RM280"));
        assertFalse(joined(chosen).contains("RM199"));
    }

    @Test
    void inactivePromoDoesNotWin() {
        KnowledgeChunk menu = chunk("menu", "menu.pdf", "Botox RM280", Instant.parse("2026-12-01T00:00:00Z"));
        Promotion promo = promo("Botox weekend", "Botox RM199", false, TODAY.minusDays(1), TODAY.plusDays(2));

        List<RagPassage> chosen = LatestPricePicker.apply(
                "How much is Botox?",
                Collections.singletonList(passage(menu)),
                Collections.singletonList(menu),
                Collections.singletonList(promo),
                TODAY);

        assertTrue(joined(chosen).contains("Botox RM280"));
        assertFalse(joined(chosen).contains("RM199"));
    }

    @Test
    void storedTrialPriceDropsTheOldDoNotQuoteNote() {
        KnowledgeChunk menu = chunk("menu", "skin.pdf",
                "Rejuran skin booster. Listed price: first trial from RM299.",
                Instant.parse("2026-12-20T00:00:00Z"));
        KnowledgeChunk withheld = chunk("old", "nuvo-public",
                "No treatment price was visible. Do not state a price. Ask the guest to WhatsApp for the current fee.",
                Instant.parse("2026-11-25T00:00:00Z"));

        List<RagPassage> chosen = LatestPricePicker.apply(
                "rejuran price",
                Arrays.asList(passage(withheld), passage(menu)),
                Arrays.asList(menu, withheld),
                Collections.<Promotion>emptyList(),
                TODAY);

        assertTrue(joined(chosen).contains("RM299"));
        assertFalse(joined(chosen).contains("Do not state a price"));
        assertFalse(joined(chosen).contains("current fee"));
    }

    @Test
    void nextChunkOfTheSameUploadKeepsTheTrialPrice() {
        KnowledgeChunk named = chunk("pdf", "ant core.pdf",
                "## Price\nFrom RM200\n## Medical Skin Boosters\nRejuran Healer",
                Instant.parse("2026-12-20T18:16:18Z"));
        named.setId(160L);
        KnowledgeChunk price = chunk("pdf", "ant core.pdf",
                "## Price\nFirst Trial from RM299",
                Instant.parse("2026-12-20T18:16:18Z"));
        price.setId(161L);

        List<RagPassage> chosen = LatestPricePicker.apply(
                "how much rejuran?",
                Collections.singletonList(passage(named)),
                Arrays.asList(price, named),
                Collections.<Promotion>emptyList(),
                TODAY);

        assertTrue(joined(chosen).contains("Rejuran Healer"));
        assertTrue(joined(chosen).contains("First Trial from RM299"));
    }

    private static KnowledgeChunk chunk(String key, String source, String content, Instant createdAt) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setDocumentKey(key);
        chunk.setDocumentTitle(source);
        chunk.setSource(source);
        chunk.setTitle(source);
        chunk.setContent(content);
        chunk.setCreatedAt(createdAt);
        return chunk;
    }

    private static RagPassage passage(KnowledgeChunk chunk) {
        RagPassage passage = new RagPassage();
        passage.setContent(chunk.getContent());
        passage.setTitle(chunk.getDocumentTitle());
        passage.setSource(chunk.getSource());
        passage.setDocumentKey(chunk.getDocumentKey());
        passage.setUploadedAt(chunk.getCreatedAt());
        return passage;
    }

    private static Promotion promo(String title, String details, boolean active, LocalDate start, LocalDate end) {
        Promotion promotion = new Promotion();
        promotion.setTitle(title);
        promotion.setDetails(details);
        promotion.setActive(active);
        promotion.setStartsOn(start);
        promotion.setEndsOn(end);
        return promotion;
    }

    private static List<RagPassage> pricePassages(List<RagPassage> passages) {
        java.util.ArrayList<RagPassage> priced = new java.util.ArrayList<RagPassage>();
        for (int i = 0; i < passages.size(); i++) {
            if (LatestPricePicker.mentionsPrice(passages.get(i).getContent())) {
                priced.add(passages.get(i));
            }
        }
        return priced;
    }

    private static String joined(List<RagPassage> passages) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < passages.size(); i++) {
            sb.append(passages.get(i).getContent()).append('\n');
        }
        return sb.toString();
    }
}
