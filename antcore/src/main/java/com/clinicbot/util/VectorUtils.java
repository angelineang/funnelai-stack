package com.clinicbot.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

public final class VectorUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private VectorUtils() {
    }

    public static String toJson(float[] vector) {
        try {
            return MAPPER.writeValueAsString(vector);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize vector", e);
        }
    }

    public static float[] fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new float[0];
        }
        try {
            List<Double> list = MAPPER.readValue(json, new TypeReference<List<Double>>() {});
            float[] out = new float[list.size()];
            for (int i = 0; i < list.size(); i++) {
                out[i] = list.get(i).floatValue();
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Cannot parse vector", e);
        }
    }

    public static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return -1.0d;
        }
        double dot = 0.0d;
        double na = 0.0d;
        double nb = 0.0d;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0.0d || nb == 0.0d) {
            return -1.0d;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
