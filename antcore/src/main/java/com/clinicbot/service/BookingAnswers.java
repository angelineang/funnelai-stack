package com.clinicbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The booking's question-and-answer record. Each company writes its own questions,
 * so they are stored as JSON instead of a fixed clinic column set.
 */
public final class BookingAnswers {

    private static final ObjectMapper JSON = new ObjectMapper();

    private BookingAnswers() {
    }

    /** Required questions that still have no answer. The list is field ids, in question order. */
    public static List<String> missing(List<IntakeSettingsService.Question> questions, Map<String, String> values) {
        List<String> missing = new ArrayList<String>();
        if (questions == null) {
            return missing;
        }
        for (int i = 0; i < questions.size(); i++) {
            IntakeSettingsService.Question question = questions.get(i);
            if (question == null || !question.required || question.field == null) {
                continue;
            }
            String answer = values == null ? null : values.get(question.field);
            if (answer == null || answer.trim().isEmpty()) {
                missing.add(question.field);
            }
        }
        return missing;
    }

    /** One object per answered question: field, question, answer. Blank answers are left out. */
    public static String write(List<IntakeSettingsService.Question> questions, Map<String, String> values) {
        ArrayNode rows = JSON.createArrayNode();
        if (questions != null) {
            for (int i = 0; i < questions.size(); i++) {
                IntakeSettingsService.Question question = questions.get(i);
                if (question == null || question.field == null) {
                    continue;
                }
                String answer = values == null ? null : values.get(question.field);
                if (answer == null || answer.trim().isEmpty()) {
                    continue;
                }
                ObjectNode row = rows.addObject();
                row.put("field", question.field);
                row.put("question", question.label == null ? question.field : question.label);
                row.put("answer", answer.trim());
            }
        }
        return rows.toString();
    }

    public static List<Map<String, String>> read(String json) {
        if (json == null || json.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JsonNode root = JSON.readTree(json);
            if (!root.isArray()) {
                return Collections.emptyList();
            }
            List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
            for (JsonNode node : root) {
                String answer = node.path("answer").asText("");
                if (answer.trim().isEmpty()) {
                    continue;
                }
                Map<String, String> row = new LinkedHashMap<String, String>();
                String field = node.path("field").asText("");
                String question = node.path("question").asText("");
                row.put("field", field);
                row.put("question", question.isEmpty() ? field : question);
                row.put("answer", answer.trim());
                rows.add(row);
            }
            return rows;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    /** Staff alert lines. Empty when the booking has no stored answers. */
    public static String lines(String json) {
        StringBuilder out = new StringBuilder();
        List<Map<String, String>> rows = read(json);
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(row.get("question")).append(": ").append(row.get("answer"));
        }
        return out.toString();
    }
}
