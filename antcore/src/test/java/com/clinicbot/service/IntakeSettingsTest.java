package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IntakeSettingsTest {

    private final IntakeSettingsService settings = new IntakeSettingsService(null, null, new HandoverRules());
    private final LeadQualifier qualifier = new LeadQualifier();

    @Test
    void interestDoesNotStartIntakeButBookingDoes() {
        Tenant tenant = new Tenant();
        Lead lead = new Lead();
        lead.setLeadType(LeadType.WARM);

        assertFalse(settings.shouldCollect(tenant, lead, "I m interested in rejuran", qualifier));
        assertFalse(settings.shouldCollect(tenant, lead, "How much is Rejuran?", qualifier));
        assertTrue(settings.shouldCollect(tenant, lead, "I want to book an appointment", qualifier));

        lead.setLeadType(LeadType.HOT);
        assertTrue(settings.shouldCollect(tenant, lead, "hello", qualifier));

        lead.setLeadType(LeadType.WARM);
        lead.setIntakePending("phone");
        assertTrue(settings.shouldCollect(tenant, lead, "I m interested in rejuran", qualifier));
    }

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
            settings.put(lead, next.field, sampleAnswer(next.field));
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

    @Test
    void listPositionIsTheSavedOrderAndAPhraseDoesNotNeedAName() {
        Map<String, Object> budget = new LinkedHashMap<String, Object>();
        budget.put("field", "budget");
        budget.put("label", "What is your budget?");
        Map<String, Object> name = new LinkedHashMap<String, Object>();
        name.put("field", "name");
        name.put("label", "What is your name?");
        java.util.List<IntakeSettingsService.Question> questions = settings.questionsFrom(Arrays.asList(budget, name));
        assertEquals("budget", questions.get(0).field);
        assertEquals(0, questions.get(0).order);
        assertEquals("name", questions.get(1).field);
        assertEquals(1, questions.get(1).order);

        Map<String, Object> named = new LinkedHashMap<String, Object>();
        named.put("label", "Refund");
        named.put("phrases", "refund");
        Map<String, Object> unnamed = new LinkedHashMap<String, Object>();
        unnamed.put("label", " ");
        unnamed.put("phrases", "lawyer, sue");
        java.util.List<IntakeSettingsService.Rule> rules = settings.rulesFrom(Arrays.asList(named, unnamed));
        assertEquals(2, rules.size());
        assertEquals(0, rules.get(0).order);
        assertEquals("", rules.get(1).label);
        assertEquals("lawyer, sue", rules.get(1).phrases);
        assertEquals(1, rules.get(1).order);
    }

    @Test
    void blankOrBadFormatKeepsPendingSlot() {
        Lead lead = new Lead();
        lead.setIntakePending("name");
        assertFalse(settings.storePendingAnswer(lead, "   "));
        assertFalse(settings.storePendingAnswer(lead, "I m interested in rejuran"));
        assertEquals("name", lead.getIntakePending());
        assertNull(lead.getName());
        assertTrue(settings.acceptsAnswer("name", "Aina Tan"));

        lead.setIntakePending("phone");
        assertFalse(settings.storePendingAnswer(lead, "hello"));
        assertEquals("phone", lead.getIntakePending());
        assertTrue(settings.acceptsAnswer("phone", "012-3456789"));

        lead.setIntakePending("age");
        assertFalse(settings.storePendingAnswer(lead, "old"));
        assertFalse(settings.acceptsAnswer("age", "999"));
        assertTrue(settings.acceptsAnswer("age", "28 years old"));
        settings.put(lead, "age", "28 years old");
        assertEquals("28", lead.getAge());
    }

    private static String sampleAnswer(String field) {
        if ("name".equals(field)) return "Aina Tan";
        if ("phone".equals(field)) return "0123456789";
        if ("age".equals(field)) return "28";
        if ("gender".equals(field)) return "Female";
        if ("location".equals(field)) return "Petaling Jaya";
        if ("occupation".equals(field)) return "Nurse";
        if ("mainConcern".equals(field)) return "Acne scars";
        if ("budget".equals(field)) return "RM500";
        if ("preferredDay".equals(field)) return "Saturday";
        if ("preferredTime".equals(field)) return "3pm";
        if ("referralSource".equals(field)) return "Instagram";
        if ("visitType".equals(field)) return "First visit";
        if ("previousTreatments".equals(field)) return "None";
        return "stated";
    }
}
