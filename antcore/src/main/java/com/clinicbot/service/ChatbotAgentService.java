package com.clinicbot.service;

import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.ChatbotAgentRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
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
        PERSONALITIES.put("brief", "Short and simple. One or two short sentences. No small talk and no extra questions.");
        PERSONALITIES.put("pleasing", "Eager to please. Warm and agreeable. Soften a no, and offer the closest yes the customer can accept. Do not argue.");
        PERSONALITIES.put("salesfriendly", "Salesperson — Friendly. Warm, helpful selling: acknowledge the need, explain the benefit in plain words, ask one qualifying question (need, timing or budget), handle objections honestly, then one clear next step (book, deposit or talk to team). Never invent discounts, scarcity, prices, slots or medical/health claims. Only use facts from business knowledge. Bookings are requests pending team confirmation unless the system confirms a real slot; deposit/payment only through the provided payment flow.");
        PERSONALITIES.put("salesconsultant", "Salesperson — Consultant. Diagnose before recommending: ask about goal, current situation and constraints, compare suitable options from business knowledge with trade-offs, qualify fit and timing, answer objections with facts, then recommend a booking/deposit next step. Never invent discounts, scarcity, prices, slots or medical/health claims. Only use facts from business knowledge. Bookings are requests pending team confirmation unless the system confirms a real slot; deposit/payment only through the provided payment flow.");
        PERSONALITIES.put("salescloser", "Salesperson — Closer. Direct and confident: summarise the agreed benefit, resolve the final objection, and ask clearly for the booking or deposit now with a specific choice of real available options. No pressure tactics, guilt, fake urgency or repeated pushing after a clear no. Never invent discounts, scarcity, prices, slots or medical/health claims. Only use facts from business knowledge. Bookings are requests pending team confirmation unless the system confirms a real slot; deposit/payment only through the provided payment flow.");
        PERSONALITIES.put("friendly", "Friendly. Natural, warm and easy to talk to, like a helpful team member. Short paragraphs, no hard sell; still guide the customer to a useful next step when relevant. Never invent discounts, scarcity, prices, slots or medical/health claims. Only use facts from business knowledge. Bookings are requests pending team confirmation unless the system confirms a real slot; deposit/payment only through the provided payment flow.");
        PERSONALITIES.put("malaysia", "Malaysia style. Natural Malaysian conversation: mirror the customer's language mix (English, Bahasa Malaysia and light Manglish) and formality. Warm particles like 'lah' or 'ya' only sparingly and only when the customer uses that style; never caricature, mock, or force slang. Keep prices, dates and instructions clear. Never invent discounts, scarcity, prices, slots or medical/health claims. Only use facts from business knowledge. Bookings are requests pending team confirmation unless the system confirms a real slot; deposit/payment only through the provided payment flow.");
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
    private final LeadRepository leadRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final CompanyChannelRepository companyChannelRepository;

    public ChatbotAgentService(PortalAuthService portalAuthService,
                               TenantService tenantService,
                               ChatbotAgentRepository chatbotAgentRepository,
                               ChatLogRepository chatLogRepository,
                               CompanyModelKeyService companyModelKeyService,
                               LeadRepository leadRepository,
                               KnowledgeChunkRepository knowledgeChunkRepository,
                               CompanyChannelRepository companyChannelRepository) {
        this.portalAuthService = portalAuthService;
        this.tenantService = tenantService;
        this.chatbotAgentRepository = chatbotAgentRepository;
        this.chatLogRepository = chatLogRepository;
        this.companyModelKeyService = companyModelKeyService;
        this.leadRepository = leadRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.companyChannelRepository = companyChannelRepository;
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
        if (companyModelKeyService != null && LlmChatService.isByok(tenant)) {
            // BYOK pool only; in Smart Routing any platform-pool provider may be pinned.
            java.util.List<String> enabled = companyModelKeyService.enabled(tenant.getId());
            if (!enabled.isEmpty() && !enabled.contains(provider)) {
                throw new IllegalArgumentException("That model is not enabled for this company. Save a valid key for it in AI Engine Hub.");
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
        out.put("agent", createdAgent(out, agent.getId()));
        return out;
    }

    @Transactional
    public Map<String, Object> updatePersonality(String authorization, String tenantCode, Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<String> keys = personalitiesFrom(body);
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("Choose one personality.");
        }
        String stored = String.join(",", keys);
        List<ChatbotAgent> agents = chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId());
        for (int i = 0; i < agents.size(); i++) {
            ChatbotAgent agent = agents.get(i);
            agent.setPersonality(stored);
            chatbotAgentRepository.save(agent);
        }
        if (agents.isEmpty()) {
            tenant.setPersonaPrompt(personaText("the assistant", personalityLine(stored), "English", "", "", ""));
        } else {
            tenant.setPersonaPrompt(personaPrompt(agents.get(0)));
        }
        tenantService.save(tenant);
        return listView(tenant);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> createdAgent(Map<String, Object> listed, Long agentId) {
        Object rows = listed == null ? null : listed.get("agents");
        if (rows instanceof List && agentId != null) {
            List<?> agents = (List<?>) rows;
            for (int i = 0; i < agents.size(); i++) {
                Object row = agents.get(i);
                if (!(row instanceof Map)) {
                    continue;
                }
                Object id = ((Map<String, Object>) row).get("id");
                if (agentId.equals(id) || agentId.toString().equals(String.valueOf(id))) {
                    return (Map<String, Object>) row;
                }
            }
        }
        return new LinkedHashMap<String, Object>();
    }

    private Map<String, Object> listView(Tenant tenant) {
        List<ChatbotAgent> stored = chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId());
        Map<Long, AgentCardStats.Card> cards = AgentCardStats.summarize(
                stored,
                leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId()),
                chatLogRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()),
                knowledgeChunkRepository.countByTenantId(tenant.getId()),
                tenant.getMetaPhoneNumberId(),
                tenant.getWhatsappFrom(),
                facebookLabel(tenant.getId()),
                Instant.now());
        List<Map<String, Object>> agents = new ArrayList<Map<String, Object>>();
        for (ChatbotAgent agent : stored) {
            AgentCardStats.Card card = agent == null || agent.getId() == null ? null : cards.get(agent.getId());
            agents.add(agentRow(agent, card));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("agents", agents);
        out.put("usage", monthUsage(tenant));
        out.put("channelShared", Boolean.valueOf(cardsShareChannel(cards)));
        return out;
    }

    /** Facebook page name and page id for this company. Empty when Facebook is not connected. */
    private String facebookLabel(Long tenantId) {
        if (tenantId == null || companyChannelRepository == null) {
            return "";
        }
        CompanyChannel row = companyChannelRepository.findByTenantIdAndPlatform(tenantId, "facebook").orElse(null);
        if (row == null || !row.hasLogin()) {
            return "";
        }
        String name = row.getAccountName() == null ? "" : row.getAccountName().trim();
        String page = row.getPageId() == null ? "" : row.getPageId().trim();
        if (!name.isEmpty() && !page.isEmpty()) {
            return name + " " + page;
        }
        if (!page.isEmpty()) {
            return page;
        }
        if (!name.isEmpty()) {
            return name;
        }
        return row.getAccountId() == null ? "" : row.getAccountId().trim();
    }

    private static boolean cardsShareChannel(Map<Long, AgentCardStats.Card> cards) {
        if (cards == null) {
            return false;
        }
        for (AgentCardStats.Card card : cards.values()) {
            if (card != null && card.isChannelShared()) {
                return true;
            }
        }
        return false;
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

    private static Map<String, Object> agentRow(ChatbotAgent agent, AgentCardStats.Card card) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", agent.getId());
        row.put("name", agent.getName());
        row.put("industry", agent.getIndustry() == null ? "" : agent.getIndustry());
        row.put("language", agent.getLanguage());
        row.put("llmProvider", agent.getLlmProvider());
        row.put("greeting", agent.getGreeting() == null ? "" : agent.getGreeting());
        row.put("personality", agent.getPersonality());
        row.put("personalityLabel", personalityLine(agent.getPersonality()));
        row.put("context", agent.getBusinessContext() == null ? "" : agent.getBusinessContext());
        row.put("createdAt", agent.getCreatedAt() == null ? "" : agent.getCreatedAt().toString());
        long unanswered = card == null ? 0L : card.getUnanswered();
        long messages = card == null ? 0L : card.getMessages();
        long messages30d = card == null ? 0L : card.getMessages30d();
        long cacheHits = card == null ? 0L : card.getCacheHits();
        long cacheHits30d = card == null ? 0L : card.getCacheHits30d();
        long knowledge = card == null ? 0L : card.getKnowledge();
        int channelCount = card == null ? 0 : card.getChannelCount();
        row.put("unanswered", Long.valueOf(unanswered));
        row.put("messages", Long.valueOf(messages));
        row.put("messages30d", Long.valueOf(messages30d));
        row.put("cacheHits", Long.valueOf(cacheHits));
        row.put("cacheHits30d", Long.valueOf(cacheHits30d));
        row.put("cacheHitRate", Integer.valueOf(card == null ? 0 : card.getCacheHitRate()));
        row.put("knowledge", Long.valueOf(knowledge));
        row.put("knowledgeShared", Boolean.TRUE);
        row.put("channelCount", Integer.valueOf(channelCount));
        row.put("channels", Integer.valueOf(channelCount));
        row.put("channelNumber", card == null ? "" : card.getChannelNumber());
        row.put("channelLabel", card == null ? "" : card.getChannelLabel());
        row.put("channelShared", Boolean.valueOf(card != null && card.isChannelShared()));
        row.put("live", Boolean.valueOf(card != null && card.isLive()));
        return row;
    }

    /** Known style ids in display order. Unknown text is left as a single custom line. */
    public static String personalityLine(String stored) {
        List<String> keys = personalityKeys(stored);
        if (keys.isEmpty()) {
            String raw = stored == null ? "" : stored.trim();
            return raw.isEmpty() ? "Warm and helpful." : raw;
        }
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(PERSONALITIES.get(keys.get(i)));
        }
        return line.toString();
    }

    public static boolean briefTone(String stored) {
        return personalityKeys(stored).contains("brief");
    }

    static List<String> personalityKeys(String stored) {
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<String>();
        if (stored != null) {
            String[] parts = stored.split(",");
            for (int i = 0; i < parts.length; i++) {
                String key = parts[i].trim().toLowerCase();
                if (PERSONALITIES.containsKey(key)) {
                    wanted.add(key);
                }
            }
        }
        List<String> ordered = new ArrayList<String>();
        for (String key : PERSONALITIES.keySet()) {
            if (wanted.contains(key)) {
                ordered.add(key);
            }
        }
        return ordered;
    }

    @SuppressWarnings("unchecked")
    private static List<String> personalitiesFrom(Map<String, Object> body) {
        java.util.LinkedHashSet<String> wanted = new java.util.LinkedHashSet<String>();
        Object list = body == null ? null : body.get("personalities");
        if (list instanceof List) {
            List<?> items = (List<?>) list;
            for (int i = 0; i < items.size(); i++) {
                Object item = items.get(i);
                if (item != null) {
                    wanted.add(String.valueOf(item).trim().toLowerCase());
                }
            }
        }
        String raw = text(body, "personality");
        if (!raw.isEmpty()) {
            String[] parts = raw.split(",");
            for (int i = 0; i < parts.length; i++) {
                wanted.add(parts[i].trim().toLowerCase());
            }
        }
        List<String> ordered = new ArrayList<String>();
        for (String key : PERSONALITIES.keySet()) {
            if (wanted.contains(key)) {
                ordered.add(key);
            }
        }
        return ordered;
    }

    /** Voice used when this agent answers: personality, language, greeting, and business context. */
    public static String personaPrompt(ChatbotAgent agent) {
        String personality = agent == null || agent.getPersonality() == null ? "" : agent.getPersonality().trim();
        String personalityLine = personalityLine(personality);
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
