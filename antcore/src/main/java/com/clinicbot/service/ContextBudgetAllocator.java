package com.clinicbot.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Explicit token budget for one bot prompt (Stage B).
 *
 * <p>The prompt is split into buckets with a fixed priority so a long
 * conversation/rules block can never crowd out the evidence:
 * <ol>
 *   <li>system + hard rules — always kept whole, never trimmed;</li>
 *   <li>answer reserve — held back so the model always has room to reply;</li>
 *   <li>evidence passages — packed in rerank order (keyword/promo hits
 *       first, then cosine) until the evidence budget is full;</li>
 *   <li>rules/history (extra instructions: booking state, verified promos,
 *       customer memory) — capped, and trimmed from the middle so the
 *       opening rules and the latest context both survive.</li>
 * </ol>
 *
 * <p>Token counts are deterministic estimates (roughly 4 chars per token,
 * CJK characters count as one token each), good enough for budgeting and
 * for the token-usage display; they are not provider billing numbers.
 * Defaults are generous, so a normal prompt is packed unchanged — only
 * pathological history/evidence sizes get trimmed. The existing
 * {@link RagChunkTrimmer} per-chunk cap still runs before packing.
 */
public final class ContextBudgetAllocator {

    private ContextBudgetAllocator() {
    }

    public static final class Plan {
        public final List<RagPassage> passages;
        public final String rulesText;
        public final int totalBudget;
        public final int systemTokens;
        public final int rulesTokens;
        public final int evidenceTokens;
        public final int questionTokens;
        public final int answerReserve;
        public final int packedPassages;
        public final int droppedPassages;
        public final boolean rulesTrimmed;

        Plan(List<RagPassage> passages, String rulesText, int totalBudget, int systemTokens,
             int rulesTokens, int evidenceTokens, int questionTokens, int answerReserve,
             int packedPassages, int droppedPassages, boolean rulesTrimmed) {
            this.passages = passages;
            this.rulesText = rulesText;
            this.totalBudget = totalBudget;
            this.systemTokens = systemTokens;
            this.rulesTokens = rulesTokens;
            this.evidenceTokens = evidenceTokens;
            this.questionTokens = questionTokens;
            this.answerReserve = answerReserve;
            this.packedPassages = packedPassages;
            this.droppedPassages = droppedPassages;
            this.rulesTrimmed = rulesTrimmed;
        }

        public int estimatedPromptTokens() {
            return systemTokens + rulesTokens + evidenceTokens + questionTokens;
        }

        /** Compact one-line record stored on the chat row for token-usage reporting. */
        public String summary() {
            return "budget=" + totalBudget
                    + ";system=" + systemTokens
                    + ";rules=" + rulesTokens
                    + ";evidence=" + evidenceTokens
                    + ";question=" + questionTokens
                    + ";answerReserve=" + answerReserve
                    + ";packed=" + packedPassages
                    + ";dropped=" + droppedPassages
                    + ";rulesTrimmed=" + (rulesTrimmed ? 1 : 0);
        }
    }

    /** Deterministic token estimate: ~4 chars/token, CJK chars ~1 token each. */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x4E00 && ch <= 0x9FFF || ch >= 0x3400 && ch <= 0x4DBF
                    || ch >= 0x3040 && ch <= 0x30FF || ch >= 0xAC00 && ch <= 0xD7AF) {
                cjk++;
            } else {
                other++;
            }
        }
        return cjk + (other + 3) / 4;
    }

    /**
     * Packs evidence and caps rules/history inside {@code totalBudget}.
     * A non-positive budget disables packing (everything kept, still measured).
     */
    public static Plan pack(String system, String rules, List<RagPassage> passages, String question,
                            int totalBudget, int answerReserve, int rulesCap, int evidenceCap) {
        int systemTokens = estimateTokens(system);
        int questionTokens = estimateTokens(question) + 16;
        List<RagPassage> input = passages == null
                ? new ArrayList<RagPassage>() : new ArrayList<RagPassage>(passages);
        String rulesText = rules == null ? "" : rules;
        if (totalBudget <= 0) {
            int evidence = 0;
            for (int i = 0; i < input.size(); i++) {
                evidence += passageTokens(input.get(i));
            }
            return new Plan(input, rulesText, 0, systemTokens, estimateTokens(rulesText),
                    evidence, questionTokens, Math.max(0, answerReserve),
                    input.size(), 0, false);
        }
        int reserve = Math.max(0, answerReserve);
        int remaining = totalBudget - systemTokens - questionTokens - reserve;
        // Evidence is allocated before rules/history so history can never
        // crowd it out; rules keep at least a small floor when budget allows.
        int evidenceBudget = Math.max(0, remaining - Math.min(Math.max(0, rulesCap), 200));
        if (evidenceCap > 0) {
            evidenceBudget = Math.min(evidenceBudget, evidenceCap);
        }
        List<RagPassage> ordered = byScore(input);
        List<RagPassage> packed = new ArrayList<RagPassage>();
        int evidenceTokens = 0;
        int dropped = 0;
        for (int i = 0; i < ordered.size(); i++) {
            RagPassage passage = ordered.get(i);
            int cost = passageTokens(passage);
            if (packed.isEmpty() || evidenceTokens + cost <= evidenceBudget) {
                // The single best passage is always kept, even if it alone
                // exceeds the budget: answering from the top evidence beats
                // answering from none. The trimmer already capped its size.
                packed.add(passage);
                evidenceTokens += cost;
            } else {
                dropped++;
            }
        }
        // Restore rerank order for the prompt (packing order is by score,
        // reading order stays as retrieval ranked it).
        List<RagPassage> inOrder = new ArrayList<RagPassage>();
        for (int i = 0; i < input.size(); i++) {
            if (packed.contains(input.get(i))) {
                inOrder.add(input.get(i));
            }
        }
        int rulesBudget = Math.max(0, remaining - evidenceTokens);
        if (rulesCap > 0) {
            rulesBudget = Math.min(rulesBudget, rulesCap);
        }
        boolean trimmed = false;
        if (estimateTokens(rulesText) > rulesBudget) {
            rulesText = trimMiddle(rulesText, rulesBudget);
            trimmed = true;
        }
        return new Plan(inOrder, rulesText, totalBudget, systemTokens,
                estimateTokens(rulesText), evidenceTokens, questionTokens, reserve,
                inOrder.size(), dropped, trimmed);
    }

    /** Keyword/promo hits first, then cosine; stable for equal scores (rerank order). */
    private static List<RagPassage> byScore(List<RagPassage> input) {
        List<RagPassage> ordered = new ArrayList<RagPassage>(input);
        Collections.sort(ordered, new Comparator<RagPassage>() {
            @Override
            public int compare(RagPassage a, RagPassage b) {
                return Double.compare(score(b), score(a));
            }
        });
        return ordered;
    }

    private static double score(RagPassage passage) {
        if (passage == null) {
            return -1.0d;
        }
        double score = passage.getCosine();
        if (passage.isKeyword()) {
            score += 1.0d;
        }
        if (passage.getLexical() > 0.0d) {
            score += Math.min(0.25d, passage.getLexical() / 40.0d);
        }
        return score;
    }

    private static int passageTokens(RagPassage passage) {
        if (passage == null) {
            return 0;
        }
        int tokens = estimateTokens(passage.getContent()) + 12;
        tokens += estimateTokens(passage.getTitle());
        tokens += estimateTokens(passage.getSource());
        return tokens;
    }

    /**
     * Trims rules/history to a token budget keeping head and tail: opening
     * rules (booking/promo guardrails) and the latest context (customer
     * memory) survive; the middle is dropped with a visible marker.
     */
    static String trimMiddle(String text, int tokenBudget) {
        if (text == null || text.isEmpty() || estimateTokens(text) <= tokenBudget) {
            return text == null ? "" : text;
        }
        if (tokenBudget <= 0) {
            return "";
        }
        String marker = "\n[... older conversation context trimmed to fit the prompt budget ...]\n";
        int markerTokens = estimateTokens(marker);
        int headBudget = Math.max(0, (tokenBudget - markerTokens) * 3 / 5);
        int tailBudget = Math.max(0, tokenBudget - markerTokens - headBudget);
        String head = takeTokens(text, headBudget, true);
        String tail = takeTokens(text, tailBudget, false);
        return head + marker + tail;
    }

    private static String takeTokens(String text, int tokenBudget, boolean fromStart) {
        if (tokenBudget <= 0) {
            return "";
        }
        if (estimateTokens(text) <= tokenBudget) {
            return text;
        }
        // Binary search the longest prefix/suffix inside the budget.
        int low = 0;
        int high = text.length();
        while (low < high) {
            int mid = (low + high + 1) / 2;
            String slice = fromStart ? text.substring(0, mid) : text.substring(text.length() - mid);
            if (estimateTokens(slice) <= tokenBudget) {
                low = mid;
            } else {
                high = mid - 1;
            }
        }
        String slice = fromStart ? text.substring(0, low) : text.substring(text.length() - low);
        // Prefer a line boundary so a rule is not cut mid-sentence.
        if (fromStart) {
            int cut = slice.lastIndexOf('\n');
            if (cut > slice.length() / 2) {
                slice = slice.substring(0, cut);
            }
        } else {
            int cut = slice.indexOf('\n');
            if (cut >= 0 && cut < slice.length() / 2) {
                slice = slice.substring(cut + 1);
            }
        }
        return slice;
    }
}
