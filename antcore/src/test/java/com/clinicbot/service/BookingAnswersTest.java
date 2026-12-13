package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingAnswersTest {

    @Test
    void storesWhateverQuestionsTheCompanyAsked() {
        IntakeSettingsService.Question party = question("partySize", "How many people?", true);
        IntakeSettingsService.Question when = question("preferredTime", "What time?", true);
        IntakeSettingsService.Question note = question("note", "Anything else?", false);
        Map<String, String> values = new LinkedHashMap<String, String>();
        values.put("partySize", "6");
        values.put("preferredTime", "7pm");

        String json = BookingAnswers.write(Arrays.asList(party, when, note), values);
        List<Map<String, String>> rows = BookingAnswers.read(json);

        assertEquals(2, rows.size());
        assertEquals("How many people?", rows.get(0).get("question"));
        assertEquals("6", rows.get(0).get("answer"));
        assertEquals("What time?", rows.get(1).get("question"));
        assertEquals("How many people?: 6\nWhat time?: 7pm", BookingAnswers.lines(json));
    }

    @Test
    void aRestaurantDoesNotNeedATreatmentColumn() {
        IntakeSettingsService.Question party = question("partySize", "How many people?", true);
        Map<String, String> values = new LinkedHashMap<String, String>();
        assertEquals(Arrays.asList("partySize"), BookingAnswers.missing(Arrays.asList(party), values));
        values.put("partySize", "4");
        assertTrue(BookingAnswers.missing(Arrays.asList(party), values).isEmpty());
    }

    private static IntakeSettingsService.Question question(String field, String label, boolean required) {
        IntakeSettingsService.Question question = new IntakeSettingsService.Question();
        question.field = field;
        question.label = label;
        question.required = required;
        return question;
    }
}
