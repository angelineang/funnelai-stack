package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelRouteScoreTest {

    private static final String CHINESE = "\u8bf7\u95ee\u4f60\u4eec\u51e0\u70b9\u5f00\u95e8";

    private static ModelRuleEngine.Choice choose(String question, List<String> keys, String industry, RouteScoreBook book) {
        return ModelRuleEngine.DEFAULT.choose(question, keys, industry, book);
    }

    @Test
    void theChoiceNamesTheRuleTheMessageFellUnder() {
        assertEquals("PHOTO", choose("[image] rash", null, null, null).getStage());
        assertEquals("CHINESE", choose(CHINESE, null, null, null).getStage());
        assertEquals("TECHNICAL", choose("Which peel is safe after retinol?", null, null, null).getStage());
        assertEquals("GENERAL", choose("Hi", null, null, null).getStage());
        assertEquals("GENERAL", choose("Hi", null, "healthcare", null).getStage());
        assertEquals("TECHNICAL", choose("Which peel is safe after retinol?", null, "healthcare", null).getStage());
    }

    @Test
    void noScoresPickTheSameModelAsBefore() {
        String[] questions = {"[image] rash", CHINESE, "Which peel is safe after retinol?", "Hi"};
        String[] industries = {null, "healthcare", "fnb", "beauty", "other"};
        List<String> keys = Arrays.asList("grok", "deepseek", "llama");
        for (String question : questions) {
            for (String industry : industries) {
                assertEquals(ModelRuleEngine.DEFAULT.decide(question, null, industry),
                        choose(question, null, industry, RouteScoreBook.EMPTY).getModel());
                assertEquals(ModelRuleEngine.DEFAULT.decide(question, keys, industry),
                        choose(question, keys, industry, RouteScoreBook.EMPTY).getModel());
            }
        }
    }

    @Test
    void aPoorRecordUsuallyHandsTheRuleToAnotherModel() {
        RouteScoreBook book = RouteScoreBook.builder().put(null, "GENERAL", "openai", 4, 16).build();
        // Null industry uses the "other" GENERAL preference (gemini first) when scores are empty.
        assertEquals("gemini", choose("Hi", null, null, RouteScoreBook.EMPTY).getModel());
        // PHOTO has no scores → written preference (gemini) stays.
        assertEquals("gemini", choose("[image] rash", null, null, book).getModel());
        // Other-industry TECHNICAL has no scores → written "other" preference (gemini) stays.
        assertEquals("gemini", choose("Which peel is safe after retinol?", null, null, book).getModel());
        // Thompson explores GENERAL: a poor openai record should lose most draws.
        int notOpenai = 0;
        for (int i = 0; i < 80; i++) {
            if (!"openai".equals(choose("Hi", null, null, book).getModel())) {
                notOpenai++;
            }
        }
        assertTrue(notOpenai >= 50, "openai wins=" + (80 - notOpenai));
    }

    @Test
    void aCompanyIsNeverGivenAModelItHasNoKeyFor() {
        RouteScoreBook book = RouteScoreBook.builder()
                .put(null, "GENERAL", "grok", 40, 0)
                .put(null, "GENERAL", "openai", 2, 38)
                .build();
        assertEquals("openai", choose("Hi", Arrays.asList("openai"), null, book).getModel());
        int llama = 0;
        int grok = 0;
        for (int i = 0; i < 80; i++) {
            if ("llama".equals(choose("Hi", Arrays.asList("openai", "llama"), null, book).getModel())) {
                llama++;
            }
            if ("grok".equals(choose("Hi", Arrays.asList("openai", "llama", "grok"), null, book).getModel())) {
                grok++;
            }
        }
        assertTrue(llama >= 50, "llama wins=" + llama);
        assertTrue(grok >= 50, "grok wins=" + grok);
    }

    @Test
    void anIndustryLearnsOnItsOwn() {
        RouteScoreBook book = RouteScoreBook.builder().put("healthcare", "GENERAL", "claude", 3, 27).build();
        assertEquals("claude", choose("Hi", null, "healthcare", RouteScoreBook.EMPTY).getModel());
        assertEquals("claude", choose("Hi", null, "law", book).getModel());
        assertEquals("claude", choose("Which peel is safe after retinol?", null, "healthcare", book).getModel());
        int notClaude = 0;
        for (int i = 0; i < 80; i++) {
            if (!"claude".equals(choose("Hi", null, "healthcare", book).getModel())) {
                notClaude++;
            }
        }
        assertTrue(notClaude >= 50, "claude wins=" + (80 - notClaude));
    }
}
