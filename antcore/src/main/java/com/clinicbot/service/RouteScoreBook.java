package com.clinicbot.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only snapshot of the learned route scores.
 *
 * It only reorders the models a rule already allows. A model with fewer than
 * MIN_SCORED judged replies in that industry and rule counts as NEUTRAL, so the
 * written order stays until there is a record. For one question, withSimilar lays
 * the record on similar past questions over that. Nothing here is random: the same
 * counts always give the same order.
 */
public final class RouteScoreBook {

    /** Judged replies a model needs, per industry and rule, before its record moves it. */
    public static final int MIN_SCORED = 20;

    /** Share of good replies assumed for a model without a record yet. */
    public static final double NEUTRAL = 0.5d;

    /**
     * Fallback score key if industry were missing. Industry is required on companies;
     * blank legacy values share the catalog Other row.
     */
    public static final String NO_INDUSTRY = "other";

    public static final RouteScoreBook EMPTY = new RouteScoreBook(
            Collections.<String, int[]>emptyMap(),
            Collections.<String, Instant>emptyMap(),
            Collections.<String, int[]>emptyMap());

    /** Industry, rule, and model to good and bad counts. */
    private final Map<String, int[]> counts;

    /** Industry and rule to the latest score update time. */
    private final Map<String, Instant> stageUpdated;

    /** For one question only: model to good and bad counts among similar past questions. */
    private final Map<String, int[]> similar;

    private RouteScoreBook(Map<String, int[]> counts, Map<String, Instant> stageUpdated, Map<String, int[]> similar) {
        this.counts = counts;
        this.stageUpdated = stageUpdated;
        this.similar = similar;
    }

    /**
     * This book for one question. A model with at least RouteExamples.MIN_SIMILAR rated
     * similar past questions is judged on those instead of on its general record.
     *
     * @param similarCounts model to {good, bad} among similar past questions of the same industry
     */
    public RouteScoreBook withSimilar(Map<String, int[]> similarCounts) {
        if (similarCounts == null || similarCounts.isEmpty()) {
            return this;
        }
        Map<String, int[]> copy = new HashMap<String, int[]>();
        for (Map.Entry<String, int[]> entry : similarCounts.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && entry.getValue().length >= 2) {
                copy.put(entry.getKey().trim().toLowerCase(), entry.getValue());
            }
        }
        return new RouteScoreBook(counts, stageUpdated, copy);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, int[]> counts = new HashMap<String, int[]>();
        private final Map<String, Instant> stageUpdated = new HashMap<String, Instant>();

        public Builder put(String industry, String stage, String model, int good, int bad) {
            return put(industry, stage, model, good, bad, null);
        }

        public Builder put(String industry, String stage, String model, int good, int bad, Instant updatedAt) {
            counts.put(key(industry, stage, model), new int[] {Math.max(0, good), Math.max(0, bad)});
            if (updatedAt != null) {
                String stageKey = stageKey(industry, stage);
                Instant prior = stageUpdated.get(stageKey);
                if (prior == null || updatedAt.isAfter(prior)) {
                    stageUpdated.put(stageKey, updatedAt);
                }
            }
            return this;
        }

        public RouteScoreBook build() {
            return new RouteScoreBook(
                    new HashMap<String, int[]>(counts),
                    new HashMap<String, Instant>(stageUpdated),
                    Collections.<String, int[]>emptyMap());
        }
    }

    public static String industryKey(String industry) {
        String id = industry == null ? "" : industry.trim().toLowerCase();
        if (id.isEmpty() || "none".equals(id)) {
            return NO_INDUSTRY;
        }
        return id;
    }

    private static String key(String industry, String stage, String model) {
        return industryKey(industry) + "|" + (stage == null ? "" : stage.trim().toUpperCase())
                + "|" + (model == null ? "" : model.trim().toLowerCase());
    }

    private static String stageKey(String industry, String stage) {
        return industryKey(industry) + "|" + (stage == null ? "" : stage.trim().toUpperCase());
    }

    public boolean isEmpty() {
        return counts.isEmpty() && similar.isEmpty();
    }

    public int good(String industry, String stage, String model) {
        int[] row = counts.get(key(industry, stage, model));
        return row == null ? 0 : row[0];
    }

    public int bad(String industry, String stage, String model) {
        int[] row = counts.get(key(industry, stage, model));
        return row == null ? 0 : row[1];
    }

    /** Latest score update for one industry and rule, or null when none. */
    public Instant lastUpdated(String industry, String stage) {
        return stageUpdated.get(stageKey(industry, stage));
    }

    /**
     * True when at least one listed model has enough judged replies for this industry and rule
     * that win-rate can move the order.
     */
    public boolean learningActive(String industry, String stage, List<String> models) {
        if (models == null) {
            return false;
        }
        for (String model : models) {
            int[] row = counts.get(key(industry, stage, model));
            if (row != null && row[0] + row[1] >= MIN_SCORED) {
                return true;
            }
        }
        return false;
    }

    /**
     * Share of good replies. Similar past questions decide when the model has enough of them,
     * then its general record for the industry and rule, and NEUTRAL when it has neither.
     */
    public double rate(String industry, String stage, String model) {
        int[] near = model == null ? null : similar.get(model.trim().toLowerCase());
        if (near != null && near[0] + near[1] >= RouteExamples.MIN_SIMILAR) {
            return (double) near[0] / (double) (near[0] + near[1]);
        }
        int[] row = counts.get(key(industry, stage, model));
        if (row == null) {
            return NEUTRAL;
        }
        int total = row[0] + row[1];
        return total < MIN_SCORED ? NEUTRAL : (double) row[0] / (double) total;
    }

    /**
     * The same models, best record first. Equal records keep the order they came in,
     * so with no record at all the written preference order is returned unchanged.
     */
    public List<String> order(final String industry, final String stage, List<String> candidates) {
        List<String> out = new ArrayList<String>(candidates);
        if (isEmpty() || out.size() < 2) {
            return out;
        }
        // Collections.sort is stable, which is what keeps ties in the written order.
        Collections.sort(out, new Comparator<String>() {
            @Override
            public int compare(String left, String right) {
                return Double.compare(rate(industry, stage, right), rate(industry, stage, left));
            }
        });
        return out;
    }
}
