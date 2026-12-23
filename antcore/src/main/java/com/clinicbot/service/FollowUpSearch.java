package com.clinicbot.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A suggestion or comparison may need a second menu search after the first chunks are known.
 * The planner names those searches. Ordinary questions never enter this path.
 */
public final class FollowUpSearch {

    static final int MAX_QUERIES = 2;

    private FollowUpSearch() {
    }

    public static boolean needsPlanner(String question) {
        String text = question == null ? "" : question.toLowerCase(Locale.ROOT);
        if (text.trim().isEmpty()) {
            return false;
        }
        if (OfferDetailAsk.isDetailAsk(question)) {
            return true;
        }
        return text.contains("compare")
                || text.contains("comparison")
                || text.contains("versus")
                || text.contains(" vs ")
                || text.contains("better for")
                || text.contains("which is better")
                || text.contains("which one")
                || text.contains("which treatment")
                || text.contains("what treatment")
                || text.contains("something for")
                || text.contains("recommend")
                || text.contains("suggest")
                || text.contains("suitable")
                || text.contains("cheaper")
                || text.contains("price")
                || text.contains("prices")
                || text.contains("how much")
                || text.contains("harga")
                || text.contains("berapa")
                || text.contains("price difference")
                || text.contains("not too expensive")
                || text.contains("lebih baik")
                || text.contains("cadang")
                || text.contains("banding")
                || text.contains("比较")
                || text.contains("推荐")
                || text.contains("哪个")
                || text.contains("多少钱")
                || text.contains("几多钱");
    }

    /** Up to two search lines. NONE, blanks, and a repeat of the original question are dropped. */
    public static List<String> queries(String plannerText, String original) {
        List<String> out = new ArrayList<String>();
        if (plannerText == null) {
            return out;
        }
        String originalKey = original == null ? "" : original.trim().toLowerCase(Locale.ROOT);
        String[] lines = plannerText.split("\\r?\\n");
        for (int i = 0; i < lines.length && out.size() < MAX_QUERIES; i++) {
            String line = lines[i].replaceFirst("^[\\s\\-*\\d.)]+", "").trim();
            if (line.isEmpty() || "none".equalsIgnoreCase(line)) {
                continue;
            }
            if (line.length() < 3 || line.length() > 80) {
                continue;
            }
            if (line.toLowerCase(Locale.ROOT).equals(originalKey) || out.contains(line)) {
                continue;
            }
            out.add(line);
        }
        return out;
    }
}
