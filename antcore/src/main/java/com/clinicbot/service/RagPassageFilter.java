package com.clinicbot.service;

import java.util.ArrayList;
import java.util.List;

/**
 * Drops low-score passages before they are pasted into the prompt.
 * A cosine hit must clear {@link #MIN_COSINE} and stay within
 * {@link #RELATIVE_OF_BEST} of the best cosine in the same set.
 * A keyword hit must clear the lexical floor and the same relative bar.
 * Nothing here names an industry.
 */
public final class RagPassageFilter {

    /** Absolute cosine floor. Below this the passage is off-topic for the question. */
    public static final double MIN_COSINE = 0.32d;

    /** Keep a hit only when it scores at least this share of the best hit. */
    public static final double RELATIVE_OF_BEST = 0.75d;

    /** Telemetry operation name. Fits {@code telemetry_log.action} varchar(128). */
    public static final String TELEMETRY_ACTION = "rag.retrieve";

    private RagPassageFilter() {
    }

    public static List<RagPassage> keep(List<RagPassage> ranked, int limit, double lexicalFloor) {
        List<RagPassage> out = new ArrayList<RagPassage>();
        if (ranked == null || ranked.isEmpty() || limit < 1) {
            return out;
        }
        double bestCosine = 0.0d;
        double bestLexical = 0.0d;
        for (int i = 0; i < ranked.size(); i++) {
            RagPassage passage = ranked.get(i);
            if (passage == null) {
                continue;
            }
            if (passage.getCosine() > bestCosine) {
                bestCosine = passage.getCosine();
            }
            if (passage.getLexical() > bestLexical) {
                bestLexical = passage.getLexical();
            }
        }
        double cosineCut = Math.max(MIN_COSINE, bestCosine * RELATIVE_OF_BEST);
        double lexicalCut = bestLexical * RELATIVE_OF_BEST;
        for (int i = 0; i < ranked.size() && out.size() < limit; i++) {
            RagPassage passage = ranked.get(i);
            if (passage == null || passage.getContent() == null || passage.getContent().trim().isEmpty()) {
                continue;
            }
            if (contains(out, passage.getContent())) {
                continue;
            }
            boolean cosineOk = passage.getCosine() >= cosineCut;
            boolean lexicalOk = passage.isKeyword()
                    && passage.getLexical() >= lexicalFloor
                    && passage.getLexical() >= lexicalCut;
            if (cosineOk || lexicalOk) {
                out.add(passage);
            }
        }
        return out;
    }

    /** Counts only. No question text, no embeddings, no tokens. */
    public static String telemetryDetail(boolean retrieved, int before, int after, boolean usedKb, String path) {
        String gate = path == null || path.trim().isEmpty() ? "ask" : path.trim();
        return "retrieved=" + (retrieved ? "1" : "0")
                + ";before=" + before
                + ";after=" + after
                + ";usedKb=" + (usedKb ? "1" : "0")
                + ";path=" + gate;
    }

    private static boolean contains(List<RagPassage> kept, String content) {
        String normalized = PromptBuilder.normalizeContent(content);
        for (int i = 0; i < kept.size(); i++) {
            String other = PromptBuilder.normalizeContent(kept.get(i).getContent());
            if (normalized.equals(other)
                    || (normalized.length() >= 80 && other.contains(normalized))) {
                return true;
            }
        }
        return false;
    }
}
