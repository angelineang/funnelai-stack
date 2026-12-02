package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IntakeSettingsTest {

    private final IntakeSettingsService settings = new IntakeSettingsService(null, null, new HandoverRules());

    @Test
    void asksSavedOrderAndStoresTheAnswer() {
        Tenant tenant = new Tenant();
        Lead lead = new Lead();
        lead.setWaUser("60123456789");
        lead.setPhone("60123456789");

        assertEquals("name", settings.nextMissing(tenant, lead).field);
        settings.put(lead, "name", "Angeline");
        assertEquals("Angeline", lead.getName());
        assertEquals("phone", settings.nextMissing(tenant, lead).field);

        tenant.setIntakeQuestions(
                "[{\"id\":\"budget\",\"field\":\"budget\",\"label\":\"What is your budget?\",\"required\":true,\"order\":0},"
                        + "{\"id\":\"name\",\"field\":\"name\",\"label\":\"What is your name?\",\"required\":true,\"order\":1}]");
        assertEquals("budget", settings.nextMissing(tenant, lead).field);

        settings.put(lead, "custom_note", "from Instagram");
        assertTrue(lead.getCustomAnswers().contains("from Instagram"));
        assertEquals("from Instagram", settings.value(lead, "custom_note"));
    }

    @Test
    void savedHandoverRulesWinInOrder() {
        Tenant tenant = new Tenant();
        tenant.setHandoverRules(
                "[{\"id\":\"REFUND\",\"label\":\"Refund\",\"phrases\":\"refund\",\"required\":true,\"medical\":false,\"order\":0}]");
        assertEquals("REFUND", settings.detect(tenant, "I want a refund and my lawyer", "neutral"));
        assertNull(settings.detect(tenant, "What is Rejuran?", "neutral"));

        tenant.setIntakeQuestions("[]");
        Lead lead = new Lead();
        assertNull(settings.nextMissing(tenant, lead));
    }

    @Test
    void icQuestionIsOptionalOnDefaultsAndSavedListsStay() {
        Tenant fresh = new Tenant();
        java.util.List<IntakeSettingsService.Question> questions = settings.questions(fresh);
        IntakeSettingsService.Question ic = questions.get(questions.size() - 1);
        assertEquals("ic", ic.field);
        assertEquals("What is your IC number?", ic.label);
        assertFalse(ic.required);
        assertEquals("name", settings.nextMissing(fresh, new Lead()).field);

        Lead lead = new Lead();
        lead.setWaUser("60111");
        IntakeSettingsService.Question next = settings.nextMissing(fresh, lead);
        int guard = 0;
        while (next != null && !"ic".equals(next.field) && guard++ < 30) {
            settings.put(lead, next.field, "stated");
            next = settings.nextMissing(fresh, lead);
        }
        assertNotNull(next);
        assertEquals("ic", next.field);
        assertFalse(next.required);

        Tenant saved = new Tenant();
        saved.setIntakeQuestions(
                "[{\"id\":\"name\",\"field\":\"name\",\"label\":\"What is your name?\",\"required\":true,\"order\":0}]");
        assertEquals(1, settings.questions(saved).size());
        assertEquals("name", settings.questions(saved).get(0).field);
        assertEquals("name", settings.nextMissing(saved, new Lead()).field);

        settings.put(lead, "ic", "  901231-14-5678-EXTRAZ  ");
        assertEquals("901231-14-5678-EXTRA", lead.getIc());
        assertEquals(20, lead.getIc().length());
        assertEquals(lead.getIc(), settings.value(lead, "ic"));
    }
}
