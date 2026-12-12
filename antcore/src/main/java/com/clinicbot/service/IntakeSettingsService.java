package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.util.Keywords;
import com.clinicbot.util.LeadFieldGuard;
import com.clinicbot.util.PhoneNumbers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-company WhatsApp questions and handover rules.
 * Intake questions are asked when the customer wants to book (or is already mid-intake).
 * Interest / treatment questions go to the bot answer first — not the booking form.
 */
@Service
public class IntakeSettingsService {

    private final TenantService tenantService;
    private final LeadRepository leadRepository;
    private final HandoverRules handoverRules;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public IntakeSettingsService(TenantService tenantService,
                                 LeadRepository leadRepository,
                                 HandoverRules handoverRules) {
        this.tenantService = tenantService;
        this.leadRepository = leadRepository;
        this.handoverRules = handoverRules;
    }

    public List<Question> questions(Tenant tenant) {
        List<Question> parsed = readQuestions(tenant.getIntakeQuestions());
        return parsed.isEmpty() && blank(tenant.getIntakeQuestions()) ? defaults() : parsed;
    }

    public List<Rule> rules(Tenant tenant) {
        List<Rule> parsed = readRules(tenant.getHandoverRules());
        return parsed.isEmpty() && blank(tenant.getHandoverRules()) ? defaultRules() : parsed;
    }

    @Transactional
    public void save(Tenant tenant, List<Question> questions, List<Rule> rules) {
        tenant.setIntakeQuestions(writeQuestions(questions));
        tenant.setHandoverRules(writeRules(rules));
        tenantService.save(tenant);
    }

    /**
     * Saves the WhatsApp reply against the question the bot just asked.
     * For name/phone (and other guarded fields), rejects bad format and keeps
     * {@code intakePending} so the bot can ask again.
     *
     * @return false when the answer format is invalid and the pending slot was kept
     */
    @Transactional
    public boolean storePendingAnswer(Lead lead, String answer) {
        if (lead == null || blank(lead.getIntakePending())) {
            return true;
        }
        // Empty reply while a slot is open → keep pending and re-prompt.
        if (blank(answer)) {
            return false;
        }
        String field = lead.getIntakePending();
        String trimmed = answer.trim();
        if (!acceptsAnswer(field, trimmed)) {
            return false;
        }
        put(lead, field, trimmed);
        // Guarded fields may still refuse inside put — keep asking if nothing was stored.
        // Phone: use getter (value() hides waUser-as-phone for nextMissing).
        if ("phone".equals(field)) {
            if (blank(lead.getPhone())) {
                return false;
            }
        } else if (blank(value(lead, field))) {
            return false;
        }
        lead.setIntakePending(null);
        leadRepository.save(lead);
        return true;
    }

    /** True when the text is an acceptable answer for this intake field. */
    public boolean acceptsAnswer(String field, String answer) {
        if (blank(field) || blank(answer)) {
            return false;
        }
        String trimmed = answer.trim();
        if ("name".equals(field)) {
            return LeadFieldGuard.validPersonName(trimmed);
        }
        if ("phone".equals(field)) {
            return LeadFieldGuard.validContactPhone(trimmed);
        }
        if ("occupation".equals(field)) {
            return LeadFieldGuard.validOccupation(trimmed);
        }
        if ("mainConcern".equals(field)) {
            return LeadFieldGuard.validMainConcern(trimmed);
        }
        if ("age".equals(field)) {
            return LeadFieldGuard.validAge(trimmed);
        }
        if ("gender".equals(field)) {
            return LeadFieldGuard.validGender(trimmed);
        }
        if ("location".equals(field)) {
            return LeadFieldGuard.validLocation(trimmed);
        }
        if ("budget".equals(field)) {
            return LeadFieldGuard.validBudget(trimmed);
        }
        if ("preferredDay".equals(field)) {
            return LeadFieldGuard.validPreferredDay(trimmed);
        }
        if ("preferredTime".equals(field)) {
            return LeadFieldGuard.validPreferredTime(trimmed);
        }
        if ("referralSource".equals(field) || "visitType".equals(field)
                || "previousTreatments".equals(field)) {
            return LeadFieldGuard.validShortAnswer(trimmed);
        }
        if ("ic".equals(field)) {
            return LeadFieldGuard.validIc(trimmed);
        }
        return LeadFieldGuard.validShortAnswer(trimmed);
    }

    /** Drops a pending intake slot so the next turn can answer the customer instead. */
    @Transactional
    public Lead clearPending(Lead lead) {
        if (lead == null || blank(lead.getIntakePending())) {
            return lead;
        }
        lead.setIntakePending(null);
        return leadRepository.save(lead);
    }

    @Transactional
    public Lead remember(Lead lead, String field) {
        lead.setIntakePending(field);
        return leadRepository.save(lead);
    }

    public Question nextMissing(Tenant tenant, Lead lead) {
        for (Question q : questions(tenant)) {
            if (blank(value(lead, q.field))) {
                return q;
            }
        }
        return null;
    }

    /**
     * Start or continue intake for booking / consultation intent, hot leads, or an open slot.
     * Name and phone answers are validated; bad format keeps the slot and re-prompts.
     * Warm treatment interest alone must not jump into name/phone before treatment answers.
     */
    public boolean shouldCollect(Tenant tenant, Lead lead, String text, LeadQualifier qualifier) {
        if (lead != null && !blank(lead.getIntakePending())) {
            return true;
        }
        // Booking or consultation → collect (and validate) name + contact.
        if (qualifier.wantsBooking(text)) {
            return true;
        }
        if (lead != null && lead.getLeadType() != null) {
            return lead.getLeadType().ordinal() >= com.clinicbot.domain.LeadType.HOT.ordinal();
        }
        return false;
    }

    public String detect(Tenant tenant, String text, String emotion) {
        if (blank(tenant.getHandoverRules())) {
            return handoverRules.detect(text, emotion);
        }
        String t = text == null ? "" : text.toLowerCase();
        for (Rule rule : rules(tenant)) {
            if (!rule.required || blank(rule.phrases)) {
                continue;
            }
            String[] parts = rule.phrases.split(",");
            List<String> phrases = new ArrayList<String>();
            for (String part : parts) {
                if (!blank(part)) {
                    phrases.add(part.trim().toLowerCase());
                }
            }
            if (!phrases.isEmpty() && Keywords.any(t, phrases.toArray(new String[phrases.size()]))) {
                return rule.id;
            }
            if ("angry".equals(emotion) && "complaint".equalsIgnoreCase(rule.id)) {
                return rule.id;
            }
        }
        return null;
    }

    public boolean isMedicalRule(Tenant tenant, String reason) {
        if (reason == null) {
            return false;
        }
        if (blank(tenant.getHandoverRules())) {
            return handoverRules.isMedical(reason);
        }
        for (Rule rule : rules(tenant)) {
            if (reason.equals(rule.id)) {
                return rule.medical;
            }
        }
        return handoverRules.isMedical(reason);
    }

    public void applyExtracted(Lead lead, Map<String, String> extracted) {
        if (extracted == null) {
            return;
        }
        for (Map.Entry<String, String> entry : extracted.entrySet()) {
            if (!blank(entry.getValue())) {
                put(lead, entry.getKey(), entry.getValue().trim());
            }
        }
    }

    public String value(Lead lead, String field) {
        if (lead == null || field == null) {
            return null;
        }
        if ("name".equals(field)) return lead.getName();
        if ("ic".equals(field)) return lead.getIc();
        if ("phone".equals(field)) {
            if (lead.getPhone() != null && lead.getPhone().equals(lead.getWaUser())) {
                return null;
            }
            return lead.getPhone();
        }
        if ("age".equals(field)) return lead.getAge();
        if ("gender".equals(field)) return lead.getGender();
        if ("location".equals(field)) return lead.getLocation();
        if ("occupation".equals(field)) return lead.getOccupation();
        if ("mainConcern".equals(field)) return lead.getMainConcern();
        if ("budget".equals(field)) return lead.getBudget();
        if ("preferredDay".equals(field)) return lead.getPreferredDay();
        if ("preferredTime".equals(field)) return lead.getPreferredTime();
        if ("referralSource".equals(field)) return lead.getReferralSource();
        if ("visitType".equals(field)) return lead.getVisitType();
        if ("previousTreatments".equals(field)) return lead.getPreviousTreatments();
        if ("treatment".equals(field)) return lead.getInterestTreatment();
        return custom(lead).get(field);
    }

    public void put(Lead lead, String field, String value) {
        if ("ic".equals(field)) {
            lead.setIc(clipIc(value));
            return;
        }
        String v = value.length() > 500 ? value.substring(0, 500) : value;
        if ("name".equals(field)) {
            if (LeadFieldGuard.validPersonName(v)) {
                lead.setName(v);
            }
        } else if ("phone".equals(field)) {
            if (LeadFieldGuard.validContactPhone(v)) {
                String canonical = PhoneNumbers.canonical(v);
                if (canonical != null) {
                    lead.setPhone(canonical);
                }
            }
        } else if ("age".equals(field)) {
            if (LeadFieldGuard.validAge(v)) {
                lead.setAge(LeadFieldGuard.normalizeAge(v));
            }
        } else if ("gender".equals(field)) {
            if (LeadFieldGuard.validGender(v)) {
                lead.setGender(v);
            }
        } else if ("location".equals(field)) {
            if (LeadFieldGuard.validLocation(v)) {
                lead.setLocation(v);
            }
        } else if ("occupation".equals(field)) {
            if (LeadFieldGuard.validOccupation(v)) {
                lead.setOccupation(v);
            }
        } else if ("mainConcern".equals(field)) {
            if (LeadFieldGuard.validMainConcern(v)) {
                lead.setMainConcern(v);
            }
        } else if ("budget".equals(field)) {
            if (LeadFieldGuard.validBudget(v)) {
                lead.setBudget(v);
            }
        } else if ("preferredDay".equals(field)) {
            if (LeadFieldGuard.validPreferredDay(v)) {
                lead.setPreferredDay(v);
            }
        } else if ("preferredTime".equals(field)) {
            if (LeadFieldGuard.validPreferredTime(v)) {
                lead.setPreferredTime(v);
            }
        } else if ("referralSource".equals(field)) {
            if (LeadFieldGuard.validShortAnswer(v)) {
                lead.setReferralSource(v);
            }
        } else if ("visitType".equals(field)) {
            if (LeadFieldGuard.validShortAnswer(v)) {
                lead.setVisitType(v);
            }
        } else if ("previousTreatments".equals(field)) {
            if (LeadFieldGuard.validShortAnswer(v)) {
                lead.setPreviousTreatments(v);
            }
        } else if ("treatment".equals(field)) {
            if (LeadFieldGuard.validShortAnswer(v)) {
                lead.setInterestTreatment(v);
            }
        }
        else {
            Map<String, String> map = custom(lead);
            map.put(field, v);
            lead.setCustomAnswers(writeMap(map));
        }
    }

    public List<Question> defaults() {
        List<Question> list = new ArrayList<Question>();
        addQ(list, "name", "What is your name?", true);
        addQ(list, "phone", "What is your phone number?", true);
        addQ(list, "age", "How old are you?", true);
        addQ(list, "gender", "What is your gender?", true);
        addQ(list, "location", "Where are you located?", true);
        addQ(list, "occupation", "What is your occupation?", true);
        addQ(list, "mainConcern", "What is your main concern?", true);
        addQ(list, "budget", "What is your budget?", true);
        addQ(list, "preferredDay", "Which day do you prefer for the appointment?", true);
        addQ(list, "preferredTime", "What time do you prefer?", true);
        addQ(list, "referralSource", "How did you find Nuvo Clinic?", true);
        addQ(list, "visitType", "Is this your first visit, or are you an existing customer?", true);
        addQ(list, "previousTreatments", "What aesthetic treatments have you had before?", true);
        addQ(list, "ic", "What is your IC number?", false);
        return list;
    }

    public List<Rule> defaultRules() {
        List<Rule> list = new ArrayList<Rule>();
        addR(list, HandoverRules.EMERGENCY, "Emergency",
                "emergency, kecemasan, can't breathe, sesak nafas, chest pain, pengsan, 呼吸困难, 胸痛", true);
        addR(list, HandoverRules.PREGNANCY, "Pregnancy",
                "pregnant, pregnancy, mengandung, hamil, breastfeeding, menyusu, 怀孕, 哺乳", true);
        addR(list, HandoverRules.COMPLICATION, "Medical complication",
                "complication, infection, bleeding, allergic, side effect, bengkak, 过敏, 出血, 副作用", true);
        addR(list, HandoverRules.PRESCRIPTION, "Prescription",
                "prescription, antibiotic, dosage, ubat apa, ozempic, 处方", true);
        addR(list, HandoverRules.COMPLEX_HISTORY, "Complex medical history",
                "diabetes, heart disease, cancer, medical history, 糖尿病, 心脏病", true);
        addR(list, HandoverRules.LEGAL, "Legal", "lawyer, sue, police, saman, 律师", false);
        addR(list, HandoverRules.REFUND, "Refund", "refund, money back, pulangkan duit, 退款", false);
        addR(list, HandoverRules.COMPLAINT, "Complaint", "complaint, complain, aduan, scam, 投诉, 骗子", false);
        addR(list, HandoverRules.PRICE_NEGOTIATION, "Price negotiation",
                "discount, cheaper, boleh kurang, negotiate, 便宜一点", false);
        return list;
    }

    public List<Map<String, Object>> questionMaps(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Question q : questions(tenant)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", q.id);
            row.put("field", q.field);
            row.put("label", q.label);
            row.put("required", q.required);
            rows.add(row);
        }
        return rows;
    }

    public List<Map<String, Object>> ruleMaps(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Rule r : rules(tenant)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", r.id);
            row.put("label", r.label);
            row.put("phrases", r.phrases);
            row.put("required", r.required);
            row.put("medical", r.medical);
            rows.add(row);
        }
        return rows;
    }

    public List<Question> questionsFrom(List<Map<String, Object>> rows) {
        List<Question> list = new ArrayList<Question>();
        if (rows == null) {
            return list;
        }
        int i = 0;
        for (Map<String, Object> row : rows) {
            Question q = new Question();
            q.field = text(row.get("field"));
            q.label = text(row.get("label"));
            q.id = text(row.get("id"));
            if (blank(q.field)) {
                q.field = "custom_" + System.currentTimeMillis() + "_" + i;
            }
            if (blank(q.id)) {
                q.id = q.field;
            }
            if (blank(q.label)) {
                continue;
            }
            q.required = bool(row.get("required"));
            q.order = i++;
            list.add(q);
        }
        return list;
    }

    public List<Rule> rulesFrom(List<Map<String, Object>> rows) {
        List<Rule> list = new ArrayList<Rule>();
        if (rows == null) {
            return list;
        }
        int i = 0;
        for (Map<String, Object> row : rows) {
            Rule r = new Rule();
            r.label = text(row.get("label"));
            r.phrases = text(row.get("phrases"));
            r.id = text(row.get("id"));
            if (blank(r.phrases)) {
                continue;
            }
            if (blank(r.id)) {
                r.id = "rule_" + System.currentTimeMillis() + "_" + i;
            }
            r.required = bool(row.get("required"));
            r.medical = bool(row.get("medical"));
            r.order = i++;
            list.add(r);
        }
        return list;
    }

    private void addQ(List<Question> list, String field, String label, boolean required) {
        Question q = new Question();
        q.id = field;
        q.field = field;
        q.label = label;
        q.required = required;
        q.order = list.size();
        list.add(q);
    }

    private void addR(List<Rule> list, String id, String label, String phrases, boolean medical) {
        Rule r = new Rule();
        r.id = id;
        r.label = label;
        r.phrases = phrases;
        r.required = true;
        r.medical = medical;
        r.order = list.size();
        list.add(r);
    }

    private Map<String, String> custom(Lead lead) {
        Map<String, String> map = new LinkedHashMap<String, String>();
        if (blank(lead.getCustomAnswers())) {
            return map;
        }
        try {
            JsonNode node = objectMapper.readTree(lead.getCustomAnswers());
            Iterator<String> names = node.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                map.put(name, node.path(name).asText(""));
            }
        } catch (Exception ignored) {
            return map;
        }
        return map;
    }

    private String writeMap(Map<String, String> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }

    private List<Question> readQuestions(String json) {
        List<Question> list = new ArrayList<Question>();
        if (blank(json)) {
            return list;
        }
        try {
            for (JsonNode node : objectMapper.readTree(json)) {
                Question q = new Question();
                q.id = node.path("id").asText(null);
                q.field = node.path("field").asText(null);
                q.label = node.path("label").asText("");
                q.required = node.path("required").asBoolean(true);
                q.order = node.path("order").asInt(list.size());
                if (!blank(q.label) && !blank(q.field)) {
                    list.add(q);
                }
            }
        } catch (Exception ignored) {
            return new ArrayList<Question>();
        }
        return list;
    }

    private List<Rule> readRules(String json) {
        List<Rule> list = new ArrayList<Rule>();
        if (blank(json)) {
            return list;
        }
        try {
            for (JsonNode node : objectMapper.readTree(json)) {
                Rule r = new Rule();
                r.id = node.path("id").asText(null);
                r.label = node.path("label").asText("");
                r.phrases = node.path("phrases").asText("");
                r.required = node.path("required").asBoolean(true);
                r.medical = node.path("medical").asBoolean(false);
                r.order = node.path("order").asInt(list.size());
                if (!blank(r.id) && !blank(r.phrases)) {
                    list.add(r);
                }
            }
        } catch (Exception ignored) {
            return new ArrayList<Rule>();
        }
        return list;
    }

    private String writeQuestions(List<Question> questions) {
        ArrayNode arr = objectMapper.createArrayNode();
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            ObjectNode node = arr.addObject();
            node.put("id", q.id);
            node.put("field", q.field);
            node.put("label", q.label);
            node.put("required", q.required);
            node.put("order", i);
        }
        return arr.toString();
    }

    private String writeRules(List<Rule> rules) {
        ArrayNode arr = objectMapper.createArrayNode();
        for (int i = 0; i < rules.size(); i++) {
            Rule r = rules.get(i);
            ObjectNode node = arr.addObject();
            node.put("id", r.id);
            node.put("label", r.label);
            node.put("phrases", r.phrases);
            node.put("required", r.required);
            node.put("medical", r.medical);
            node.put("order", i);
        }
        return arr.toString();
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static boolean bool(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        return "true".equalsIgnoreCase(text(value));
    }

    static String clipIc(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > 20 ? trimmed.substring(0, 20) : trimmed;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public static class Question {
        public String id;
        public String field;
        public String label;
        public boolean required;
        public int order;
    }

    public static class Rule {
        public String id;
        public String label;
        public String phrases;
        public boolean required;
        public boolean medical;
        public int order;
    }
}
