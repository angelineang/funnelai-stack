package com.clinicbot.service;

import java.util.List;

/**
 * Turns retrieval evidence into a 0..1 confidence score for one bot answer.
 *
 * <p>The point is not precision — it is a gate. Strong, unambiguous retrieval
 * answers directly; weak retrieval asks a clarifying question; very weak
 * retrieval (or an LLM failure, or a price/booking question with no matching
 * knowledge) must not guess and hands over to a human instead.
 *
 * <p>Pure and static so it can be unit-tested without Spring or a database.
 */
public final class ConfidenceScorer {

    public static final String BAND_HIGH = "HIGH";
    public static final String BAND_MEDIUM = "MEDIUM";
    public static final String BAND_LOW = "LOW";

    public static final String ACTION_ANSWER = "ANSWER";
    public static final String ACTION_CLARIFY = "CLARIFY";
    public static final String ACTION_HANDOVER = "HANDOVER";

    private ConfidenceScorer() {
    }

    public static final class Result {
        public final double score;
        public final String band;
        public final String action;

        Result(double score, double clarifyThreshold, double handoverThreshold) {
            this.score = clamp(score);
            if (this.score < handoverThreshold) {
                this.band = BAND_LOW;
                this.action = ACTION_HANDOVER;
            } else if (this.score < clarifyThreshold) {
                this.band = BAND_MEDIUM;
                this.action = ACTION_CLARIFY;
            } else {
                this.band = BAND_HIGH;
                this.action = ACTION_ANSWER;
            }
        }
    }

    /**
     * @param passages      kept retrieval passages (may be empty/null)
     * @param cacheScore    QA-cache cosine when the answer came from cache, else negative
     * @param llmError      the model call failed
     * @param allowGeneral  empty knowledge but a general-knowledge answer is allowed
     *                      (not a price/booking question)
     */
    public static Result score(List<RagPassage> passages, double cacheScore, boolean llmError,
                               boolean allowGeneral, double clarifyThreshold, double handoverThreshold) {
        if (llmError) {
            return new Result(0.0d, clarifyThreshold, handoverThreshold);
        }
        if (cacheScore >= 0.0d) {
            // Cache hits already cleared a high cosine gate (default 0.92).
            return new Result(Math.max(0.85d, cacheScore), clarifyThreshold, handoverThreshold);
        }
        if (passages == null || passages.isEmpty()) {
            // No company knowledge matched. General answers are usable but never
            // "high confidence"; price/booking questions must hand over.
            return new Result(allowGeneral ? 0.45d : 0.05d, clarifyThreshold, handoverThreshold);
        }
        double best = -1.0d;
        double second = -1.0d;
        double bestLexical = 0.0d;
        for (RagPassage p : passages) {
            if (p == null) {
                continue;
            }
            double cosine = p.getCosine();
            if (cosine > best) {
                second = best;
                best = cosine;
            } else if (cosine > second) {
                second = cosine;
            }
            if (p.getLexical() > bestLexical) {
                bestLexical = p.getLexical();
            }
        }
        if (best < 0.0d) {
            best = 0.0d;
        }
        // Cosine is the main evidence. A clear margin over the runner-up and a
        // real keyword (BM25) hit both raise trust; many weak passages do not.
        double score = 0.15d + 0.75d * clamp(best);
        if (second >= 0.0d && best - second >= 0.08d) {
            score += 0.05d;
        }
        if (bestLexical >= 2.0d) {
            score += 0.05d;
        } else if (bestLexical >= 0.8d) {
            score += 0.02d;
        }
        if (passages.size() >= 3 && best >= 0.35d) {
            score += 0.03d;
        }
        return new Result(score, clarifyThreshold, handoverThreshold);
    }

    static double clamp(double value) {
        if (value < 0.0d) {
            return 0.0d;
        }
        if (value > 1.0d) {
            return 1.0d;
        }
        return value;
    }
}
