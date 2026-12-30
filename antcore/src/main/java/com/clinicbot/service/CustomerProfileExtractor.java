package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pulls customer details the person actually stated. Never fills a value they did not give. */
@Service
public class CustomerProfileExtractor {

    public static final List<String> FIELDS = Collections.unmodifiableList(Arrays.asList(
            "name", "phone", "age", "gender", "location", "occupation", "mainConcern", "budget",
            "preferredDay", "preferredTime", "referralSource", "visitType", "previousTreatments", "treatment"));

    private static final String SYSTEM =
            "Extract customer details from ONE WhatsApp message to a clinic. Return only a JSON object with these keys: "
                    + "name, phone, age, gender, location, occupation, mainConcern, budget, preferredDay, preferredTime, "
                    + "referralSource, visitType, previousTreatments, treatment. "
                    + "Use null for anything the customer did not clearly state in this message. Never guess. "
                    + "name is only a person's name they gave (e.g. \"my name is Aina\"). Never put greetings, interest lines, "
                    + "treatment names, or the whole message into name, phone, or occupation. "
                    + "phone is only a phone number with digits. "
                    + "occupation is only a job or role. Interest like \"I am interested in Rejuran\" belongs in treatment, not occupation or phone. "
                    + "Greetings like hi/hello are not mainConcern. "
                    + "visitType is \"first\" or \"existing\" only when stated. "
                    + "preferredDay is the day or date as the customer said it, plus the calendar date in brackets when it can be worked out from today. "
                    + "referralSource is how they found the clinic (for example Instagram, friend, BNI, Google). "
                    + "treatment is the clinic treatment they want, as they named it. "
                    + "mainConcern is the skin, hair, body, or health concern in a few words. "
                    + "The message may be English, Bahasa Malaysia, or mixed.";

    private static final Pattern NAME = Pattern.compile(
            "(?i)(?:my name is|i am|i'm|nama saya|saya)\\s+([A-Za-z][A-Za-z'\\- ]{1,40}?)(?=[,.!?]|$| and | dan )");
    private static final Pattern AGE = Pattern.compile("(?i)(\\d{2})\\s*(?:years old|yo|tahun)");
    private static final Pattern PHONE = Pattern.compile("(\\+?6?0\\d[\\d\\- ]{7,12}\\d)");
    private static final Pattern TIME = Pattern.compile(
            "(?i)\\b(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)|pukul\\s*\\d{1,2}(?:[:.]\\d{2})?)\\b");
    private static final Pattern DAY = Pattern.compile(
            "(?i)\\b(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|"
                    + "esok|lusa|hari ini|isnin|selasa|rabu|khamis|jumaat|sabtu|ahad)\\b");

    private final OpenAiClientService openAiClientService;
    private final CompanyModelKeyService companyModelKeyService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CustomerProfileExtractor(OpenAiClientService openAiClientService) {
        this(openAiClientService, null);
    }

    @Autowired
    public CustomerProfileExtractor(OpenAiClientService openAiClientService,
                                    CompanyModelKeyService companyModelKeyService) {
        this.openAiClientService = openAiClientService;
        this.companyModelKeyService = companyModelKeyService;
    }

    public Map<String, String> extract(String text) {
        return extract(null, text);
    }

    /**
     * BYOK tenants use their saved OpenAI key (no platform fallback when missing);
     * Smart Routing tenants use the platform key and saved keys stay inactive.
     * Embeddings are not called here.
     */
    public Map<String, String> extract(Tenant tenant, String text) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (text == null || text.trim().length() < 3 || MetaSystemEvent.isSystemText(text)) {
            // Meta system/call notices are not customer words; extracting
            // "within the next 7 days" as a preferred date was the bug.
            return out;
        }
        boolean byok = LlmChatService.isByok(tenant);
        String companyKey = byok ? companyOpenAiKey(tenant) : "";
        if (byok && companyKey.isEmpty()) {
            return fallback(text);
        }
        if (openAiClientService != null && (companyKey.length() > 0 || !"MOCK".equals(openAiClientService.provider()))) {
            String prompt = SYSTEM + " Today is " + LocalDate.now() + ".";
            OpenAiClientService.LlmResult llm = companyKey.isEmpty()
                    ? openAiClientService.chat(prompt, text)
                    : openAiClientService.chat(prompt, text, companyKey);
            if (parseInto(llm.getContent(), out)) {
                return out;
            }
        }
        return fallback(text);
    }

    private String companyOpenAiKey(Tenant tenant) {
        if (companyModelKeyService == null || tenant == null || tenant.getId() == null) {
            return "";
        }
        String secret = companyModelKeyService.secret(tenant.getId(), "openai");
        return secret == null ? "" : secret.trim();
    }

    boolean parseInto(String content, Map<String, String> out) {
        if (content == null) {
            return false;
        }
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(content.substring(start, end + 1));
            for (String field : FIELDS) {
                JsonNode value = node.get(field);
                if (value != null && !value.isNull()) {
                    String s = value.asText("").trim();
                    if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) {
                        out.put(field, s.length() > 250 ? s.substring(0, 250) : s);
                    }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Used when the model is mocked or returns something that is not JSON. */
    Map<String, String> fallback(String text) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        Matcher name = NAME.matcher(text.trim());
        if (name.find()) {
            out.put("name", name.group(1).trim());
        }
        Matcher age = AGE.matcher(text);
        if (age.find()) {
            out.put("age", age.group(1));
        }
        Matcher phone = PHONE.matcher(text);
        if (phone.find()) {
            out.put("phone", phone.group(1).replaceAll("[\\- ]", ""));
        }
        Matcher time = TIME.matcher(text);
        if (time.find()) {
            out.put("preferredTime", time.group(1).trim());
        }
        Matcher day = DAY.matcher(text);
        if (day.find()) {
            out.put("preferredDay", day.group(1).trim());
        }
        String t = text.toLowerCase();
        if (t.contains("first time") || t.contains("first visit") || t.contains("kali pertama")) {
            out.put("visitType", "first");
        } else if (t.contains("existing customer") || t.contains("came before") || t.contains("pernah datang")) {
            out.put("visitType", "existing");
        }
        return out;
    }
}
