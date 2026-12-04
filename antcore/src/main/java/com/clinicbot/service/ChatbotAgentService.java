package com.clinicbot.service;

import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.ChatbotAgentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stores a chatbot for the signed-in company and writes its persona onto that company. */
@Service
public class ChatbotAgentService {

    private static final Map<String, String> PERSONALITIES = new LinkedHashMap<String, String>();
    private static final Map<String, String> LANGUAGES = new LinkedHashMap<String, String>();

    static {
        PERSONALITIES.put("gentle", "Gentle & Empathetic. Warm, patient, soft-spoken. Best for healthcare, wellness, counseling.");
        PERSONALITIES.put("professional", "Professional & Direct. Clear, concise, business-like. Best for B2B, legal, finance, consulting.");
        PERSONALITIES.put("playful", "Playful & Friendly. Chatty, fun, uses emojis. Best for F&B, lifestyle, fashion, youth brands.");
        PERSONALITIES.put("confident", "Confident & Cocky. Bold, assertive, with swagger. Best for luxury, performance, lifestyle premium brands.");
        PERSONALITIES.put("calm", "Calm & Trustworthy. Measured, reassuring, patient. Best for insurance, medical, financial services.");
        PERSONALITIES.put("chatty", "Chatty & Warm. Hospitality-first, remembers the customer. Best for hotels, restaurants, aesthetics.");
        PERSONALITIES.put("expert", "Expert & Technical. Deep product knowledge, precise, no fluff. Best for engineering, automotive, specialty equipment.");
        LANGUAGES.put("en", "English");
        LANGUAGES.put("ms", "Bahasa Malaysia");
        LANGUAGES.put("zh", "Mandarin");
        LANGUAGES.put("yue", "Cantonese");
    }

    private final PortalAuthService portalAuthService;
    private final TenantService tenantService;
    private final ChatbotAgentRepository chatbotAgentRepository;
    private final ChatLogRepository chatLogRepository;
    private final CompanyModelKeyService companyModelKeyService;

    public ChatbotAgentService(PortalAuthService portalAuthService,
                               TenantService tenantService,
                               ChatbotAgentRepository chatbotAgentRepository,
                               ChatLogRepository chatLogRepository,
                               CompanyModelKeyService companyModelKeyService) {
        this.portalAuthService = portalAuthService;
        this.tenantService = tenantService;
        this.chatbotAgentRepository = chatbotAgentRepository;
        this.chatLogRepository = chatLogRepository;
        this.companyModelKeyService = companyModelKeyService;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> list(String authorization, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return listView(tenant);
    }

    @Transactional
    public Map<String, Object> create(String authorization, String tenantCode, Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String name = text(body, "name");
        if (name.isEmpty() || name.length() > 128) {
            throw new IllegalArgumentException("Bot name is required.");
        }
        String personality = text(body, "personality");
        String personalityLine = PERSONALITIES.get(personality);
        if (personalityLine == null) {
            throw new IllegalArgumentException("Choose one personality.");
        }
        String language = text(body, "language");
        if (language.isEmpty()) {
            language = "en";
        }
        String languageName = LANGUAGES.get(language);
        if (languageName == null) {
            throw new IllegalArgumentException("Choose a language.");
        }
        String industry = clip(text(body, "industry"), 128);
        String provider = clip(text(body, "llmProvider"), 64).trim().toLowerCase().replace('_', '-');
        if (provider.isEmpty() || "azure".equals(provider) || "azure-openai".equals(provider)) {
            provider = "openai";
        }
        if (!CompanyModelKeyService.isProvider(provider)) {
            throw new IllegalArgumentException("Choose a language model.");
        }
        if (companyModelKeyService != null) {
            java.util.List<String> enabled = companyModelKeyService.enabled(tenant.getId());
            if (!enabled.isEmpty() && !enabled.contains(provider)) {
                throw new IllegalArgumentException("That model is not enabled for this company.");
            }
        }
        String greeting = clip(text(body, "greeting"), 1000);
        String context = text(body, "context");
        if (context.length() > 8000) {
            context = context.substring(0, 8000);
        }
        ChatbotAgent agent = new ChatbotAgent();
        agent.setTenantId(tenant.getId());
        agent.setName(name);
        agent.setIndustry(industry);
        agent.setLanguage(language);
        agent.setLlmProvider(provider);
        agent.setGreeting(greeting);
        agent.setPersonality(personality);
        agent.setBusinessContext(context);
        agent = chatbotAgentRepository.save(agent);
        tenant.setPersonaPrompt(personaPrompt(agent));
        tenant.setLocale(language.equals("yue") ? "zh" : language);
        tenant.setBrandVoice(language);
        tenantService.save(tenant);
        Map<String, Object> out = listView(tenant);
        out.put("agent", agentRow(agent));
        return out;
    }

    private Map<String, Object> listView(Tenant tenant) {
        List<Map<String, Object>> agents = new ArrayList<Map<String, Object>>();
        for (ChatbotAgent agent : chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId())) {
            agents.add(agentRow(agent));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("agents", agents);
        out.put("usage", monthUsage(tenant));
        return out;
    }

    /** Company totals for the UTC month. Chatbots do not store their own counters. */
    private Map<String, Object> monthUsage(Tenant tenant) {
        Instant since = YearMonth.now(ZoneOffset.UTC).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long tokens = chatLogRepository.sumTokensUsedSince(tenant.getId(), since);
        long messages = chatLogRepository.countByTenantIdAndCreatedAtGreaterThanEqual(tenant.getId(), since);
        long cacheHits = chatLogRepository.countByTenantIdAndCreatedAtGreaterThanEqualAndCacheHit(tenant.getId(), since, true);
        Map<String, Object> usage = new LinkedHashMap<String, Object>();
        usage.put("tokensMonth", Long.valueOf(tokens == null ? 0L : tokens.longValue()));
        usage.put("messagesMonth", Long.valueOf(messages));
        usage.put("cacheHitsMonth", Long.valueOf(cacheHits));
        return usage;
    }

    private static Map<String, Object> agentRow(ChatbotAgent agent) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", agent.getId());
        row.put("name", agent.getName());
        row.put("industry", agent.getIndustry() == null ? "" : agent.getIndustry());
        row.put("language", agent.getLanguage());
        row.put("llmProvider", agent.getLlmProvider());
        row.put("greeting", agent.getGreeting() == null ? "" : agent.getGreeting());
        row.put("personality", agent.getPersonality());
        row.put("personalityLabel", PERSONALITIES.get(agent.getPersonality()));
        row.put("context", agent.getBusinessContext() == null ? "" : agent.getBusinessContext());
        row.put("createdAt", agent.getCreatedAt() == null ? "" : agent.getCreatedAt().toString());
        return row;
    }

    /** Voice used when this agent answers: personality, language, greeting, and business context. */
    public static String personaPrompt(ChatbotAgent agent) {
        String personality = agent == null || agent.getPersonality() == null ? "" : agent.getPersonality().trim();
        String personalityLine = PERSONALITIES.get(personality);
        if (personalityLine == null) {
            personalityLine = personality.isEmpty() ? "Warm and helpful." : personality;
        }
        String language = agent == null || agent.getLanguage() == null ? "" : agent.getLanguage().trim();
        String languageName = LANGUAGES.get(language);
        if (languageName == null) {
            languageName = language.isEmpty() ? "English" : language;
        }
        String name = agent == null || agent.getName() == null || agent.getName().trim().isEmpty()
                ? "the assistant" : agent.getName().trim();
        String greeting = agent == null || agent.getGreeting() == null ? "" : agent.getGreeting().trim();
        String industry = agent == null || agent.getIndustry() == null ? "" : agent.getIndustry().trim();
        String context = agent == null || agent.getBusinessContext() == null ? "" : agent.getBusinessContext().trim();
        return personaText(name, personalityLine, languageName, greeting, industry, context);
    }

    /** Message-catalog locale for this agent. Cantonese uses the Chinese catalog plus a Cantonese instruction. */
    public static String agentLocale(ChatbotAgent agent, String fallback) {
        if (agent == null || agent.getLanguage() == null || agent.getLanguage().trim().isEmpty()) {
            return fallback == null || fallback.trim().isEmpty() ? "en" : fallback.trim();
        }
        String language = agent.getLanguage().trim().toLowerCase();
        if ("yue".equals(language)) {
            return "zh";
        }
        return language;
    }

    private static String personaText(String name, String personalityLine, String languageName,
                                      String greeting, String industry, String context) {
        StringBuilder text = new StringBuilder();
        text.append("You are ").append(name).append(", the chatbot for this company.");
        if (!industry.isEmpty()) {
            text.append(" Industry: ").append(industry).append(".");
        }
        text.append(" Personality and tone: ").append(personalityLine);
        text.append(" Use that tone in every reply.");
        text.append(" Reply in ").append(languageName).append(".");
        if (greeting.isEmpty()) {
            text.append(" Open with a short default greeting in that personality.");
        } else {
            text.append(" Greeting: ").append(greeting).append(".");
        }
        if (!context.isEmpty()) {
            text.append("\nBusiness context:\n").append(context);
        }
        return text.toString();
    }

    private static String text(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private static String clip(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
