package com.clinicbot.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Okapi BM25 over a small in-memory candidate set (Java 8, no Lucene).
 * IDF is {@code ln(1 + (N - df + 0.5) / (df + 0.5))} with k1 = 1.2 and b = 0.75,
 * so scores stay non-negative. Each distinct query term is scored once.
 * Callers normalize by the max score in the same set (0 when that max is 0).
 */
public final class Bm25 {

    /** Term-frequency saturation. */
    private static final double K1 = 1.2d;
    /** Document-length normalization. */
    private static final double B = 0.75d;

    private Bm25() {
    }

    /**
     * BM25 of {@code query} against each document, same order as {@code documents}.
     * Document frequency and average length are taken from this list only.
     */
    public static double[] scores(List<String> documents, String query) {
        int n = documents == null ? 0 : documents.size();
        double[] out = new double[n];
        if (n == 0) {
            return out;
        }
        List<String> queryTerms = distinct(tokenize(query));
        if (queryTerms.isEmpty()) {
            return out;
        }

        List<Map<String, Integer>> termFreqs = new ArrayList<Map<String, Integer>>();
        int[] docLens = new int[n];
        long totalTokens = 0L;
        Map<String, Integer> docFreq = new HashMap<String, Integer>();

        for (int i = 0; i < n; i++) {
            List<String> tokens = tokenize(documents.get(i));
            docLens[i] = tokens.size();
            totalTokens += tokens.size();
            Map<String, Integer> tf = new HashMap<String, Integer>();
            Set<String> seen = new HashSet<String>();
            for (int t = 0; t < tokens.size(); t++) {
                String token = tokens.get(t);
                Integer count = tf.get(token);
                tf.put(token, count == null ? Integer.valueOf(1) : Integer.valueOf(count.intValue() + 1));
                if (seen.add(token)) {
                    Integer docs = docFreq.get(token);
                    docFreq.put(token, docs == null ? Integer.valueOf(1) : Integer.valueOf(docs.intValue() + 1));
                }
            }
            termFreqs.add(tf);
        }

        double avgdl = totalTokens == 0L ? 0.0d : (double) totalTokens / (double) n;
        for (int i = 0; i < n; i++) {
            Map<String, Integer> tf = termFreqs.get(i);
            double normLen = avgdl == 0.0d ? 0.0d : (double) docLens[i] / avgdl;
            double sum = 0.0d;
            for (int q = 0; q < queryTerms.size(); q++) {
                String term = queryTerms.get(q);
                Integer freq = tf.get(term);
                int f = freq == null ? 0 : freq.intValue();
                if (f == 0) {
                    continue;
                }
                Integer docs = docFreq.get(term);
                int nqi = docs == null ? 0 : docs.intValue();
                double idf = Math.log(1.0d + ((n - nqi + 0.5d) / (nqi + 0.5d)));
                double denom = f + K1 * (1.0d - B + B * normLen);
                if (denom == 0.0d) {
                    continue;
                }
                sum += idf * ((f * (K1 + 1.0d)) / denom);
            }
            out[i] = sum;
        }
        return out;
    }

    private static List<String> distinct(List<String> tokens) {
        return new ArrayList<String>(new LinkedHashSet<String>(tokens));
    }

    /**
     * Lowercase letters and digits; ASCII tokens shorter than 2 characters are dropped.
     * Han characters have no spaces, so each run becomes overlapping two-character tokens
     * (a lone character stays as it is).
     */
    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<String>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }
        String lower = text.toLowerCase();
        StringBuilder current = new StringBuilder();
        StringBuilder han = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (isHan(ch)) {
                pushToken(tokens, current);
                han.append(ch);
                continue;
            }
            pushHan(tokens, han);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                current.append(ch);
            } else {
                pushToken(tokens, current);
            }
        }
        pushToken(tokens, current);
        pushHan(tokens, han);
        return tokens;
    }

    private static boolean isHan(char ch) {
        return (ch >= '\u4e00' && ch <= '\u9fff') || (ch >= '\u3400' && ch <= '\u4dbf');
    }

    private static void pushHan(List<String> tokens, StringBuilder han) {
        int n = han.length();
        if (n == 1) {
            tokens.add(han.toString());
        } else {
            for (int i = 0; i + 1 < n; i++) {
                tokens.add(han.substring(i, i + 2));
            }
        }
        han.setLength(0);
    }

    private static void pushToken(List<String> tokens, StringBuilder current) {
        if (current.length() > 1) {
            tokens.add(current.toString());
        }
        current.setLength(0);
    }
}
