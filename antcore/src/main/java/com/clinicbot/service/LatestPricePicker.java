package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Promotion;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Picks the price a customer should hear.
 * Uploaded notes are the price source. When several uploads name a price for the same item,
 * the newest upload wins. An active promotion that names that item and stores its own price
 * wins over the document price. A price that is not stored is never added.
 */
public final class LatestPricePicker {

    private static final Pattern STORED_PRICE = Pattern.compile(
            "(?i)(?:rm|myr)\\s*\\d|\\d+(?:\\.\\d+)?\\s*(?:rm|myr|ringgit)");

    private static final String[] STOP = {
            "how", "much", "price", "prices", "harga", "berapa", "cost", "fee", "fees",
            "the", "for", "all", "and", "you", "your", "what", "is", "are", "do", "does",
            "a", "an", "of", "to", "me", "please", "this", "that", "with", "from",
            "rm", "myr", "ringgit", "promo", "promotion", "promosi"
    };

    private LatestPricePicker() {
    }

    public static boolean mentionsPrice(String text) {
        return text != null && STORED_PRICE.matcher(text).find();
    }

    /**
     * {@code chunksNewestFirst} must already be ordered by upload time, newest first.
     * Non-price notes stay. Older price notes for the asked item are removed.
     */
    public static List<RagPassage> apply(String question, List<RagPassage> kept,
                                         List<KnowledgeChunk> chunksNewestFirst,
                                         List<Promotion> promotions, LocalDate today) {
        // Stage B: superseded chunks never win a price, even if a caller
        // still passes them in the newest-first list.
        chunksNewestFirst = currentOnly(chunksNewestFirst);
        List<RagPassage> out = new ArrayList<RagPassage>();
        if (kept != null) {
            out.addAll(kept);
        }
        List<String> items = itemTokens(question);
        if (items.isEmpty()) {
            keepNewestPricePerItem(out, chunksNewestFirst);
        } else {
            List<KnowledgeChunk> matching = matchingPriceChunks(chunksNewestFirst, items);
            if (!matching.isEmpty()) {
                KnowledgeChunk newest = matching.get(0);
                String winningKey = documentKey(newest);
                dropOlderPrices(out, items, winningKey, newest.getCreatedAt());
                addMissing(out, matching, winningKey, newest.getCreatedAt());
                addFollowingPrice(out, newest, chunksNewestFirst);
            }
        }
        Promotion promo = winningPromo(items, promotions, today, out);
        if (promo != null && mentionsPrice(promoText(promo))) {
            dropItemPrices(out, items);
            out.add(0, promoPassage(promo));
        }
        dropWithheldPrices(out);
        return out;
    }

    /** An older note that forbids prices stays only when no stored fee was found. */
    private static void dropWithheldPrices(List<RagPassage> passages) {
        boolean stored = false;
        for (int i = 0; i < passages.size(); i++) {
            RagPassage passage = passages.get(i);
            if (passage != null && mentionsPrice(passage.getContent())) {
                stored = true;
                break;
            }
        }
        if (!stored) {
            return;
        }
        for (int i = passages.size() - 1; i >= 0; i--) {
            RagPassage passage = passages.get(i);
            if (passage != null && withholdsPrice(passage.getContent()) && !mentionsPrice(passage.getContent())) {
                passages.remove(i);
            }
        }
    }

    static boolean withholdsPrice(String text) {
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("do not state a price")
                || lower.contains("no treatment price")
                || lower.contains("for the current fee")
                || lower.contains("for the current price");
    }

    public static List<String> itemTokens(String question) {
        List<String> tokens = new ArrayList<String>();
        if (question == null) {
            return tokens;
        }
        String[] parts = question.toLowerCase(Locale.ROOT).split("[^a-z0-9\\u4e00-\\u9fff]+");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.length() < 3 || stop(part) || tokens.contains(part)) {
                continue;
            }
            tokens.add(part);
        }
        return tokens;
    }

    /**
     * A vague price question has no item name. Each price line keeps only the newest upload
     * of that same line's item words.
     */
    private static void keepNewestPricePerItem(List<RagPassage> passages, List<KnowledgeChunk> chunksNewestFirst) {
        if (chunksNewestFirst == null) {
            return;
        }
        java.util.Map<String, KnowledgeChunk> newestByItem = new java.util.LinkedHashMap<String, KnowledgeChunk>();
        for (int i = 0; i < chunksNewestFirst.size(); i++) {
            KnowledgeChunk chunk = chunksNewestFirst.get(i);
            if (chunk == null || !mentionsPrice(chunk.getContent())) {
                continue;
            }
            String item = itemLabel(chunk);
            if (!item.isEmpty() && !newestByItem.containsKey(item)) {
                newestByItem.put(item, chunk);
            }
        }
        for (java.util.Map.Entry<String, KnowledgeChunk> entry : newestByItem.entrySet()) {
            List<String> item = new ArrayList<String>();
            item.add(entry.getKey());
            KnowledgeChunk newest = entry.getValue();
            dropOlderPrices(passages, item, documentKey(newest), newest.getCreatedAt());
        }
    }

    private static String itemLabel(KnowledgeChunk chunk) {
        String text = chunk.getContent() == null ? "" : chunk.getContent().toLowerCase(Locale.ROOT);
        java.util.regex.Matcher matcher = STORED_PRICE.matcher(text);
        String before = matcher.find() ? text.substring(0, matcher.start()) : text;
        List<String> words = itemTokens(before);
        if (words.isEmpty()) {
            words = itemTokens(chunk.getDocumentTitle());
        }
        if (words.isEmpty()) {
            return "";
        }
        return words.get(words.size() - 1);
    }

    private static List<KnowledgeChunk> matchingPriceChunks(List<KnowledgeChunk> chunks, List<String> items) {
        List<KnowledgeChunk> matching = new ArrayList<KnowledgeChunk>();
        if (chunks == null) {
            return matching;
        }
        for (int i = 0; i < chunks.size(); i++) {
            KnowledgeChunk chunk = chunks.get(i);
            if (chunk == null || !mentionsPrice(chunk.getContent())) {
                continue;
            }
            if (coversItem(chunk.getContent(), items) || coversItem(chunk.getDocumentTitle(), items)
                    || coversItem(chunk.getTitle(), items)) {
                matching.add(chunk);
            }
        }
        return matching;
    }

    private static void dropOlderPrices(List<RagPassage> passages, List<String> items,
                                        String winningKey, Instant winningAt) {
        for (int i = passages.size() - 1; i >= 0; i--) {
            RagPassage passage = passages.get(i);
            if (passage == null || !mentionsPrice(passage.getContent()) || !coversItem(passageText(passage), items)) {
                continue;
            }
            if (!sameUpload(passage, winningKey, winningAt)) {
                passages.remove(i);
            }
        }
    }

    private static void dropItemPrices(List<RagPassage> passages, List<String> items) {
        for (int i = passages.size() - 1; i >= 0; i--) {
            RagPassage passage = passages.get(i);
            if (passage != null && mentionsPrice(passage.getContent()) && coversItem(passageText(passage), items)
                    && !"promotion".equals(passage.getSource())) {
                passages.remove(i);
            }
        }
    }

    /**
     * A menu can name the treatment in one chunk and the price in the next chunk of the same upload.
     */
    private static void addFollowingPrice(List<RagPassage> passages, KnowledgeChunk named,
                                          List<KnowledgeChunk> chunksNewestFirst) {
        if (named == null || named.getId() == null || chunksNewestFirst == null) {
            return;
        }
        KnowledgeChunk next = null;
        for (int i = 0; i < chunksNewestFirst.size(); i++) {
            KnowledgeChunk chunk = chunksNewestFirst.get(i);
            if (chunk == null || chunk.getId() == null || chunk.getId().longValue() <= named.getId().longValue()) {
                continue;
            }
            if (!sameDocument(named, chunk)) {
                continue;
            }
            if (next == null || chunk.getId().longValue() < next.getId().longValue()) {
                next = chunk;
            }
        }
        if (next == null || next.getContent() == null || !mentionsPrice(next.getContent())) {
            return;
        }
        for (int i = 0; i < passages.size(); i++) {
            RagPassage passage = passages.get(i);
            if (passage != null && next.getContent().equals(passage.getContent())) {
                return;
            }
        }
        passages.add(passageOf(next));
    }

    private static boolean sameDocument(KnowledgeChunk left, KnowledgeChunk right) {
        String a = documentKey(left);
        String b = documentKey(right);
        if (a != null && b != null) {
            return a.equals(b);
        }
        String title = left.getDocumentTitle();
        return title != null && title.equals(right.getDocumentTitle());
    }

    private static void addMissing(List<RagPassage> passages, List<KnowledgeChunk> matching,
                                   String winningKey, Instant winningAt) {
        Set<String> seen = new LinkedHashSet<String>();
        for (int i = 0; i < passages.size(); i++) {
            if (passages.get(i) != null && passages.get(i).getContent() != null) {
                seen.add(passages.get(i).getContent());
            }
        }
        for (int i = 0; i < matching.size(); i++) {
            KnowledgeChunk chunk = matching.get(i);
            if (!sameUpload(chunk, winningKey, winningAt) || chunk.getContent() == null || !seen.add(chunk.getContent())) {
                continue;
            }
            passages.add(passageOf(chunk));
        }
    }

    private static Promotion winningPromo(List<String> items, List<Promotion> promotions,
                                          LocalDate today, List<RagPassage> passages) {
        if (promotions == null || today == null) {
            return null;
        }
        for (int i = 0; i < promotions.size(); i++) {
            Promotion promo = promotions.get(i);
            if (promo == null || !promo.runsOn(today)) {
                continue;
            }
            String text = promoText(promo);
            if (!items.isEmpty() && coversItem(text, items)) {
                return promo;
            }
            if (items.isEmpty() && coversRetrievedItem(text, passages)) {
                return promo;
            }
        }
        return null;
    }

    private static boolean coversRetrievedItem(String promoText, List<RagPassage> passages) {
        for (int i = 0; i < passages.size(); i++) {
            RagPassage passage = passages.get(i);
            if (passage == null) {
                continue;
            }
            List<String> words = itemTokens(passage.getTitle() == null ? "" : passage.getTitle());
            words.addAll(itemTokens(passage.getContent()));
            if (coversItem(promoText, words)) {
                return true;
            }
        }
        return false;
    }

    private static boolean coversItem(String text, List<String> items) {
        if (items == null || items.isEmpty()) {
            return true;
        }
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (int i = 0; i < items.size(); i++) {
            if (lower.contains(items.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameUpload(RagPassage passage, String winningKey, Instant winningAt) {
        if (passage.getDocumentKey() != null && !passage.getDocumentKey().trim().isEmpty() && winningKey != null) {
            return winningKey.equals(passage.getDocumentKey());
        }
        return winningAt != null && winningAt.equals(passage.getUploadedAt());
    }

    private static boolean sameUpload(KnowledgeChunk chunk, String winningKey, Instant winningAt) {
        String key = documentKey(chunk);
        if (key != null && winningKey != null) {
            return winningKey.equals(key);
        }
        return winningAt != null && winningAt.equals(chunk.getCreatedAt());
    }

    private static RagPassage passageOf(KnowledgeChunk chunk) {
        RagPassage passage = new RagPassage();
        passage.setContent(chunk.getContent());
        String title = chunk.getDocumentTitle() == null ? "" : chunk.getDocumentTitle().trim();
        if (title.isEmpty() && chunk.getTitle() != null) {
            title = chunk.getTitle().trim();
        }
        passage.setTitle(title);
        passage.setSource(chunk.getSource());
        passage.setDocumentKey(chunk.getDocumentKey());
        passage.setUploadedAt(chunk.getCreatedAt());
        passage.setVersion(chunk.getVersion());
        passage.setEffectiveAt(chunk.getEffectiveAt());
        passage.setSectionPath(chunk.getSectionPath());
        passage.setSuperseded(chunk.getSupersededAt() != null);
        passage.setChunkId(chunk.getId());
        passage.setKeyword(true);
        return passage;
    }

    private static RagPassage promoPassage(Promotion promo) {
        RagPassage passage = new RagPassage();
        passage.setTitle(promo.getTitle());
        passage.setSource("promotion");
        String details = promo.getDetails() == null ? "" : promo.getDetails().trim();
        passage.setContent(details.isEmpty() ? promo.getTitle() : promo.getTitle() + "\n" + details);
        passage.setKeyword(true);
        return passage;
    }

    static List<KnowledgeChunk> currentOnly(List<KnowledgeChunk> chunks) {
        List<KnowledgeChunk> out = new ArrayList<KnowledgeChunk>();
        if (chunks != null) {
            for (int i = 0; i < chunks.size(); i++) {
                KnowledgeChunk chunk = chunks.get(i);
                if (chunk != null && chunk.getSupersededAt() == null) {
                    out.add(chunk);
                }
            }
        }
        return out;
    }

    private static String promoText(Promotion promo) {
        String title = promo.getTitle() == null ? "" : promo.getTitle();
        String details = promo.getDetails() == null ? "" : promo.getDetails();
        return title + "\n" + details;
    }

    private static String passageText(RagPassage passage) {
        String title = passage.getTitle() == null ? "" : passage.getTitle();
        String content = passage.getContent() == null ? "" : passage.getContent();
        return title + "\n" + content;
    }

    private static String documentKey(KnowledgeChunk chunk) {
        if (chunk.getDocumentKey() == null || chunk.getDocumentKey().trim().isEmpty()) {
            return null;
        }
        return chunk.getDocumentKey().trim();
    }

    private static boolean stop(String word) {
        for (int i = 0; i < STOP.length; i++) {
            if (STOP[i].equals(word)) {
                return true;
            }
        }
        return false;
    }
}
