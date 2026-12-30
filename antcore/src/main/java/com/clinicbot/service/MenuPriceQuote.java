package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a stored menu price for the treatment the customer asked about.
 * A product name and its price can sit in neighbouring chunks of the same upload.
 */
public final class MenuPriceQuote {

    private static final Pattern PRICE_LINE = Pattern.compile(
            "(?i)((?:first\\s+trial|trial|promotion|normal|from)\\s+)?(?:from\\s+)?(?:rm|myr)\\s*\\d+(?:\\.\\d+)?");

    private MenuPriceQuote() {
    }

    /** Short customer line, or null when no stored price matches the asked treatment. */
    public static String reply(String question, String interest, List<KnowledgeChunk> newestFirst) {
        String item = askedItem(question, interest);
        if (item.isEmpty()) {
            return null;
        }
        String price = findPrice(item, newestFirst);
        if (price == null || price.isEmpty()) {
            return null;
        }
        return title(item) + " " + price + ".";
    }

    static String askedItem(String question, String interest) {
        List<String> asked = LatestPricePicker.itemTokens(question);
        if (!asked.isEmpty()) {
            return asked.get(asked.size() - 1);
        }
        if (interest == null || interest.trim().isEmpty() || "general".equalsIgnoreCase(interest.trim())) {
            return "";
        }
        List<String> known = LatestPricePicker.itemTokens(interest);
        return known.isEmpty() ? "" : known.get(0);
    }

    static String findPrice(String item, List<KnowledgeChunk> newestFirst) {
        if (item == null || item.isEmpty() || newestFirst == null) {
            return null;
        }
        // Stage B: a superseded price list must never quote again.
        newestFirst = LatestPricePicker.currentOnly(newestFirst);
        KnowledgeChunk named = newestNamed(item, newestFirst);
        if (named == null) {
            return null;
        }
        String after = priceAfterItem(named.getContent(), item);
        if (after != null) {
            return after;
        }
        KnowledgeChunk next = nextChunk(named, newestFirst);
        if (next != null) {
            String following = firstPrice(next.getContent());
            if (following != null) {
                return following;
            }
        }
        for (int i = 0; i < newestFirst.size(); i++) {
            KnowledgeChunk chunk = newestFirst.get(i);
            if (chunk == null || chunk.getContent() == null || !containsItem(chunk.getContent(), item)) {
                continue;
            }
            String price = priceAfterItem(chunk.getContent(), item);
            if (price != null) {
                return price;
            }
        }
        return null;
    }

    private static KnowledgeChunk newestNamed(String item, List<KnowledgeChunk> newestFirst) {
        for (int i = 0; i < newestFirst.size(); i++) {
            KnowledgeChunk chunk = newestFirst.get(i);
            if (chunk != null && containsItem(chunk.getContent(), item)) {
                return chunk;
            }
        }
        return null;
    }

    private static KnowledgeChunk nextChunk(KnowledgeChunk current, List<KnowledgeChunk> chunks) {
        if (current == null || current.getId() == null) {
            return null;
        }
        KnowledgeChunk best = null;
        for (int i = 0; i < chunks.size(); i++) {
            KnowledgeChunk chunk = chunks.get(i);
            if (chunk == null || chunk.getId() == null || chunk.getId().longValue() <= current.getId().longValue()) {
                continue;
            }
            if (!sameDocument(current, chunk)) {
                continue;
            }
            if (best == null || chunk.getId().longValue() < best.getId().longValue()) {
                best = chunk;
            }
        }
        return best;
    }

    private static boolean sameDocument(KnowledgeChunk left, KnowledgeChunk right) {
        String a = left.getDocumentKey();
        String b = right.getDocumentKey();
        if (a != null && !a.trim().isEmpty() && b != null && !b.trim().isEmpty()) {
            return a.trim().equals(b.trim());
        }
        String title = left.getDocumentTitle();
        return title != null && title.equals(right.getDocumentTitle());
    }

    private static String priceAfterItem(String content, String item) {
        if (content == null) {
            return null;
        }
        String lower = content.toLowerCase(Locale.ROOT);
        int at = lower.indexOf(item.toLowerCase(Locale.ROOT));
        if (at < 0) {
            return null;
        }
        return firstPrice(content.substring(at));
    }

    private static String firstPrice(String content) {
        if (content == null) {
            return null;
        }
        Matcher matcher = PRICE_LINE.matcher(content);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group().replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT)
                .replace("rm", "RM").replace("myr", "RM");
    }

    private static boolean containsItem(String content, String item) {
        return content != null && content.toLowerCase(Locale.ROOT).contains(item.toLowerCase(Locale.ROOT));
    }

    private static String title(String item) {
        if (item == null || item.isEmpty()) {
            return "";
        }
        return item.substring(0, 1).toUpperCase(Locale.ROOT) + item.substring(1);
    }
}
