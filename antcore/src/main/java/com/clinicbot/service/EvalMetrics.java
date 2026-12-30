package com.clinicbot.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stage C deterministic, offline RAG evaluation metrics. No LLM is required:
 * retrieval quality is measured against the golden evidence declared per eval
 * case, and groundedness is measured by checking every number in the answer
 * against the evidence passages that entered the prompt.
 *
 * <p>Definitions (also shown in the portal so staff are not misled):
 * <ul>
 *   <li><b>Evidence Recall@k</b> — fraction of a case's expected evidence
 *       groups (chunk ids / titles / keywords; alternatives inside a group,
 *       any one match hits the group) matched by at least one passage
 *       in the top-k retrieved. This is golden-evidence recall, not
 *       whole-corpus recall: the total number of relevant chunks in a tenant's
 *       knowledge base is not known.</li>
 *   <li><b>nDCG@10</b> — binary relevance (passage matches any expected
 *       group); the ideal ranking puts the relevant passages found in the
 *       top-10 first, so this measures ordering quality (the total relevant
 *       count in the whole corpus is unknown). Capped at 1.</li>
 *   <li><b>Citation precision</b> — share of numbers stated in answers that
 *       appear in the evidence (or in the customer's own question, or in the
 *       case's expected numbers). Numbers the customer supplied are never
 *       counted against the bot.</li>
 *   <li><b>Grounded rate</b> — share of answers with zero unsupported numbers.</li>
 * </ul>
 * Cases with no expected evidence are excluded from recall/nDCG averages and
 * counted separately; they still contribute to groundedness.
 */
public final class EvalMetrics {

    private static final Pattern NUMBER = Pattern.compile(
            "(?<![\\d.])\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|(?<![\\d.])\\d+(?:\\.\\d+)?");

    private EvalMetrics() {
    }

    /** Normalized numbers in text, de-duplicated, in first-seen order. */
    public static List<String> numbersIn(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<String>();
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            String normalized = normalizeNumber(matcher.group());
            if (!normalized.isEmpty() && seen.add(normalized)) {
                out.add(normalized);
            }
        }
        return out;
    }

    /** "RM 1,299.00" and "1299" are the same evidence number. */
    public static String normalizeNumber(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.replace(",", "").trim();
        int dot = value.indexOf('.');
        if (dot >= 0) {
            String whole = value.substring(0, dot);
            String fraction = value.substring(dot + 1).replaceAll("0+$", "");
            value = fraction.isEmpty() ? whole : whole + "." + fraction;
        }
        value = value.replaceFirst("^0+(?=\\d)", "");
        return value;
    }

    /**
     * Numbers the answer states that no evidence supports. Numbers from the
     * customer's question (e.g. "give me 90% off", "RM100 vs RM300") and the
     * case's expected numbers are treated as supported.
     */
    public static List<String> unsupportedNumbers(String answer, String question,
                                                  List<String> evidenceTexts,
                                                  List<String> expectedNumbers) {
        Set<String> supported = new LinkedHashSet<String>();
        supported.addAll(numbersIn(question));
        if (evidenceTexts != null) {
            for (String evidence : evidenceTexts) {
                supported.addAll(numbersIn(evidence));
            }
        }
        if (expectedNumbers != null) {
            for (String expected : expectedNumbers) {
                supported.add(normalizeNumber(expected));
            }
        }
        List<String> out = new ArrayList<String>();
        for (String number : numbersIn(answer)) {
            if (!supported.contains(number)) {
                out.add(number);
            }
        }
        return out;
    }

    /** True when a retrieved passage matches any expected chunk id / title / keyword. */
    public static boolean relevant(RagPassage passage, List<Long> expectedChunkIds,
                                   List<String> expectedTitles, List<String> evidenceKeywords) {
        if (passage == null) {
            return false;
        }
        if (expectedChunkIds != null && passage.getChunkId() != null
                && expectedChunkIds.contains(passage.getChunkId())) {
            return true;
        }
        if (expectedTitles != null) {
            for (String title : expectedTitles) {
                if (containsIgnoreCase(passage.getTitle(), title)
                        || containsIgnoreCase(passage.getSectionPath(), title)) {
                    return true;
                }
            }
        }
        if (evidenceKeywords != null) {
            for (String keyword : evidenceKeywords) {
                if (containsIgnoreCase(passage.getContent(), keyword)
                        || containsIgnoreCase(passage.getTitle(), keyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Evidence Recall@k: fraction of expected evidence groups hit within the
     * top-k. Alternatives inside one group (for example title words in three
     * languages) need only one match. Returns -1 when the case declares no
     * expected evidence (not scored).
     */
    public static double recallAt(List<RagPassage> retrieved, int k,
                                  List<Long> expectedChunkIds, List<String> expectedTitles,
                                  List<String> evidenceKeywords) {
        int groups = itemCount(expectedChunkIds, expectedTitles, evidenceKeywords);
        if (groups == 0) {
            return -1.0d;
        }
        List<RagPassage> top = topK(retrieved, k);
        int found = 0;
        if (expectedChunkIds != null && !expectedChunkIds.isEmpty()) {
            for (RagPassage passage : top) {
                if (passage.getChunkId() != null && expectedChunkIds.contains(passage.getChunkId())) {
                    found++;
                    break;
                }
            }
        }
        if (expectedTitles != null && !expectedTitles.isEmpty() && foundItems(top, expectedTitles, true) > 0) {
            found++;
        }
        if (evidenceKeywords != null && !evidenceKeywords.isEmpty() && foundItems(top, evidenceKeywords, false) > 0) {
            found++;
        }
        return (double) found / (double) groups;
    }

    /**
     * nDCG@10 with binary relevance. Returns -1 when the case declares no
     * expected evidence (not scored).
     */
    public static double ndcgAt10(List<RagPassage> retrieved,
                                  List<Long> expectedChunkIds, List<String> expectedTitles,
                                  List<String> evidenceKeywords) {
        int groups = itemCount(expectedChunkIds, expectedTitles, evidenceKeywords);
        if (groups == 0) {
            return -1.0d;
        }
        double dcg = 0.0d;
        List<RagPassage> top = topK(retrieved, 10);
        for (int i = 0; i < top.size(); i++) {
            if (relevant(top.get(i), expectedChunkIds, expectedTitles, evidenceKeywords)) {
                dcg += 1.0d / (Math.log(i + 2.0d) / Math.log(2.0d));
            }
        }
        int relevantInTop = 0;
        for (RagPassage passage : top) {
            if (relevant(passage, expectedChunkIds, expectedTitles, evidenceKeywords)) {
                relevantInTop++;
            }
        }
        double ideal = 0.0d;
        int idealCount = Math.min(relevantInTop, 10);
        for (int i = 0; i < idealCount; i++) {
            ideal += 1.0d / (Math.log(i + 2.0d) / Math.log(2.0d));
        }
        return ideal == 0.0d ? 0.0d : Math.min(1.0d, dcg / ideal);
    }

    /** Number of expected evidence groups (0-3): chunk ids, titles, keywords. */
    public static int itemCount(List<Long> expectedChunkIds, List<String> expectedTitles,
                                List<String> evidenceKeywords) {
        int count = 0;
        if (expectedChunkIds != null && !expectedChunkIds.isEmpty()) {
            count++;
        }
        if (expectedTitles != null && !expectedTitles.isEmpty()) {
            count++;
        }
        if (evidenceKeywords != null && !evidenceKeywords.isEmpty()) {
            count++;
        }
        return count;
    }

    private static int foundItems(List<RagPassage> top, List<String> items, boolean titleOnly) {
        int found = 0;
        if (items == null) {
            return 0;
        }
        for (String item : items) {
            for (RagPassage passage : top) {
                boolean hit = titleOnly
                        ? containsIgnoreCase(passage.getTitle(), item)
                        || containsIgnoreCase(passage.getSectionPath(), item)
                        : containsIgnoreCase(passage.getContent(), item)
                        || containsIgnoreCase(passage.getTitle(), item);
                if (hit) {
                    found++;
                    break;
                }
            }
        }
        return found;
    }

    private static List<RagPassage> topK(List<RagPassage> retrieved, int k) {
        if (retrieved == null || retrieved.isEmpty() || k <= 0) {
            return new ArrayList<RagPassage>();
        }
        return retrieved.size() <= k ? retrieved : retrieved.subList(0, k);
    }

    static boolean containsIgnoreCase(String text, String needle) {
        if (text == null || needle == null || needle.trim().isEmpty()) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(needle.trim().toLowerCase(Locale.ROOT));
    }
}
