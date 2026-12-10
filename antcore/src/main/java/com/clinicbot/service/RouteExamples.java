package com.clinicbot.service;

import com.clinicbot.util.VectorUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rated past questions held in memory, so a new question can be matched to similar
 * ones without a database read on the reply path.
 *
 * A past question counts as similar when its embedding is at least SIMILAR_MIN close
 * (cosine) and it came from the same industry. Only the newest MAX_KEPT stay in memory.
 */
public final class RouteExamples {

    /** Cosine similarity a past question needs to count as similar to the new one. */
    public static final double SIMILAR_MIN = 0.75d;

    /** Similar rated questions a model needs before that record replaces its general one. */
    public static final int MIN_SIMILAR = 5;

    public static final int MAX_KEPT = 1000;

    private static final class Example {
        private final String industry;
        private final String model;
        private final boolean good;
        private final float[] vector;

        private Example(String industry, String model, boolean good, float[] vector) {
            this.industry = industry;
            this.model = model;
            this.good = good;
            this.vector = vector;
        }
    }

    /** Oldest first, so the first entry is the one dropped when the limit is passed. */
    private final LinkedHashMap<Long, Example> byReply = new LinkedHashMap<Long, Example>();

    /** Adds or replaces the example of one rated reply. An empty vector is ignored. */
    public synchronized void put(long chatLogId, String industry, String model, boolean good, float[] vector) {
        if (vector == null || vector.length == 0 || model == null || model.trim().isEmpty()) {
            return;
        }
        Long key = Long.valueOf(chatLogId);
        byReply.remove(key);
        byReply.put(key, new Example(RouteScoreBook.industryKey(industry), model.trim().toLowerCase(), good, vector));
        Iterator<Long> oldest = byReply.keySet().iterator();
        while (byReply.size() > MAX_KEPT && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }

    public synchronized void remove(long chatLogId) {
        byReply.remove(Long.valueOf(chatLogId));
    }

    public synchronized int size() {
        return byReply.size();
    }

    /**
     * Good and bad counts per model among similar past questions of this industry.
     * Index 0 is good, index 1 is bad. Empty when nothing similar was rated.
     */
    public synchronized Map<String, int[]> similar(String industry, float[] question) {
        if (question == null || question.length == 0 || byReply.isEmpty()) {
            return Collections.emptyMap();
        }
        String wanted = RouteScoreBook.industryKey(industry);
        Map<String, int[]> out = new HashMap<String, int[]>();
        for (Example example : byReply.values()) {
            if (!wanted.equals(example.industry)) {
                continue;
            }
            // cosineSimilarity returns -1 for vectors of different length, so those never match.
            if (VectorUtils.cosineSimilarity(question, example.vector) < SIMILAR_MIN) {
                continue;
            }
            int[] row = out.get(example.model);
            if (row == null) {
                row = new int[2];
                out.put(example.model, row);
            }
            row[example.good ? 0 : 1]++;
        }
        return out;
    }
}
