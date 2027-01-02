package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.ChatbotAgentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.util.Keywords;
import com.clinicbot.util.LeadFieldGuard;
import com.clinicbot.util.PhoneNumbers;
import com.clinicbot.util.TimeoutPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Booking, promotions, handover helpers, and staff inbox for one-number WhatsApp coexistence.
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);

    private static final List<String> BOOKING_FIELDS = Arrays.asList(
            "name", "phone", "treatment", "preferredDate", "preferredTime", "visitType");

    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final PromotionRepository promotionRepository;
    private final ChatLogRepository chatLogRepository;
    private final MetaWhatsAppService metaWhatsAppService;
    private final FacebookMessengerService facebookMessengerService;
    private final LocaleService localeService;
    private final CustomerProfileExtractor customerProfileExtractor;
    private final LeadQualifier leadQualifier;
    private final HandoverRules handoverRules;
    private final CrmTagger crmTagger;
    private final IntakeSettingsService intakeSettings;
    private final ChatbotAgentRepository chatbotAgentRepository;
    private final RagService ragService;
    private final TenantRepository tenantRepository;
    private final RouteScoreService routeScoreService;
    private final BookingAvailabilityService bookingAvailabilityService;
    private final CorrectionLearningService correctionLearningService;
    private final BookingCalendarService bookingCalendarService;
    private final GoogleCalendarService googleCalendarService;
    private RecoveredChatMergeService recoveredChatMergeService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRecoveredChatMergeService(RecoveredChatMergeService recoveredChatMergeService) {
        this.recoveredChatMergeService = recoveredChatMergeService;
    }

    private BookingExpiryService bookingExpiryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingExpiryService(BookingExpiryService bookingExpiryService) {
        this.bookingExpiryService = bookingExpiryService;
    }

    private IntegrationService integrationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setIntegrationService(IntegrationService integrationService) {
        this.integrationService = integrationService;
    }

    private void emitIntegration(Tenant tenant, String event, java.util.Map<String, Object> data) {
        if (integrationService != null) integrationService.emitQuietly(tenant, event, data);
    }

    public ConversationService(LeadRepository leadRepository,
                               BookingRequestRepository bookingRequestRepository,
                               PromotionRepository promotionRepository,
                               ChatLogRepository chatLogRepository,
                               MetaWhatsAppService metaWhatsAppService,
                               FacebookMessengerService facebookMessengerService,
                               LocaleService localeService,
                               CustomerProfileExtractor customerProfileExtractor,
                               LeadQualifier leadQualifier,
                               HandoverRules handoverRules,
                               CrmTagger crmTagger,
                               IntakeSettingsService intakeSettings,
                               ChatbotAgentRepository chatbotAgentRepository,
                               RagService ragService,
                               TenantRepository tenantRepository,
                               RouteScoreService routeScoreService,
                               BookingAvailabilityService bookingAvailabilityService,
                               CorrectionLearningService correctionLearningService,
                               BookingCalendarService bookingCalendarService,
                               GoogleCalendarService googleCalendarService) {
        this.leadRepository = leadRepository;
        this.bookingRequestRepository = bookingRequestRepository;
        this.promotionRepository = promotionRepository;
        this.chatLogRepository = chatLogRepository;
        this.metaWhatsAppService = metaWhatsAppService;
        this.facebookMessengerService = facebookMessengerService;
        this.localeService = localeService;
        this.customerProfileExtractor = customerProfileExtractor;
        this.leadQualifier = leadQualifier;
        this.handoverRules = handoverRules;
        this.crmTagger = crmTagger;
        this.intakeSettings = intakeSettings;
        this.chatbotAgentRepository = chatbotAgentRepository;
        this.ragService = ragService;
        this.tenantRepository = tenantRepository;
        this.routeScoreService = routeScoreService;
        this.bookingAvailabilityService = bookingAvailabilityService;
        this.correctionLearningService = correctionLearningService;
        this.bookingCalendarService = bookingCalendarService;
        this.googleCalendarService = googleCalendarService;
    }

    /**
     * Saved agent when it still belongs to the company; otherwise the company's
     * default agent (newest). Conversation no longer asks staff to choose.
     */
    static ChatbotAgent pickAgent(Long savedAgentId, List<ChatbotAgent> companyAgents) {
        if (companyAgents == null || companyAgents.isEmpty()) {
            return null;
        }
        if (savedAgentId != null) {
            for (int i = 0; i < companyAgents.size(); i++) {
                ChatbotAgent agent = companyAgents.get(i);
                if (agent != null && savedAgentId.equals(agent.getId())) {
                    return agent;
                }
            }
        }
        return defaultAgent(companyAgents);
    }

    /** Newest company agent. One agent for every conversation for now. */
    static ChatbotAgent defaultAgent(List<ChatbotAgent> companyAgents) {
        if (companyAgents == null) {
            return null;
        }
        for (int i = 0; i < companyAgents.size(); i++) {
            ChatbotAgent agent = companyAgents.get(i);
            if (agent != null && agent.getId() != null) {
                return agent;
            }
        }
        return null;
    }

    /** First line of a new session, then the answer. Blank when the agent has no stored name. */
    public static String withAgentIntroduction(String agentName, String answer) {
        String body = answer == null ? "" : answer.trim();
        if (agentName == null || agentName.trim().isEmpty()) {
            return body;
        }
        String line = "I'm agent " + agentName.trim() + ".";
        if (body.isEmpty()) {
            return line;
        }
        if (body.startsWith(line)) {
            return body;
        }
        return line + "\n" + body;
    }

    /** Records that this session has already introduced its agent. */
    public void markAgentIntroduced(Lead lead, ChatbotAgent agent) {
        if (lead == null || agent == null || agent.getName() == null || agent.getName().trim().isEmpty()) {
            return;
        }
        if (Boolean.TRUE.equals(lead.getChatbotAgentIntroduced())) {
            return;
        }
        lead.setChatbotAgentIntroduced(Boolean.TRUE);
        if (lead.getId() != null) {
            leadRepository.save(lead);
        }
    }

    static Instant sessionDeadline(Instant now, int minutes) {
        return now.plus(TimeoutPolicy.chatMinutes(Integer.valueOf(minutes)), ChronoUnit.MINUTES);
    }

    private int chatMinutes(Tenant tenant) {
        return tenant == null ? TimeoutPolicy.DEFAULT_CHAT_MINUTES : tenant.getChatSessionMinutes();
    }

    private int chatMinutes(Long tenantId) {
        if (tenantId == null) {
            return TimeoutPolicy.DEFAULT_CHAT_MINUTES;
        }
        return chatMinutes(tenantRepository.findById(tenantId).orElse(null));
    }

    /** Open only before the stored deadline, on the server clock. */
    static boolean sessionOpen(Long agentId, Instant until, Instant now) {
        return agentId != null && until != null && now != null && now.isBefore(until);
    }

    /**
     * The last session ended, or its deadline has passed.
     * A conversation that has never had an agent is not waiting.
     */
    static boolean choiceRequired(Long agentId, Instant until, Instant now) {
        if (until == null) {
            return false;
        }
        if (agentId == null) {
            return true;
        }
        return now == null || !now.isBefore(until);
    }

    /**
     * What an inbound customer message does to the session.
     * An open session keeps its agent and moves the deadline forward.
     * A timed-out or new conversation uses the company default agent — no staff choice.
     */
    static AgentSession onCustomerMessage(Long savedAgentId, Instant until, Instant previousCustomerAt,
                                          List<ChatbotAgent> companyAgents, Instant now, int sessionMinutes) {
        Instant effectiveUntil = until;
        if (savedAgentId != null && effectiveUntil == null && previousCustomerAt != null) {
            effectiveUntil = sessionDeadline(previousCustomerAt, sessionMinutes);
        }
        if (sessionOpen(savedAgentId, effectiveUntil, now) || (savedAgentId != null && effectiveUntil == null)) {
            ChatbotAgent agent = findAgent(savedAgentId, companyAgents);
            if (agent == null) {
                agent = defaultAgent(companyAgents);
                if (agent == null) {
                    return new AgentSession(null, effectiveUntil == null ? now : effectiveUntil, true);
                }
                return new AgentSession(agent.getId(), sessionDeadline(now, sessionMinutes), true);
            }
            return new AgentSession(agent.getId(), sessionDeadline(now, sessionMinutes), true);
        }
        ChatbotAgent next = pickAgent(savedAgentId, companyAgents);
        if (next == null) {
            Instant closedAt = effectiveUntil == null ? now : effectiveUntil;
            boolean changed = savedAgentId != null || until != null;
            return new AgentSession(null, closedAt, changed);
        }
        boolean changed = savedAgentId == null
                || !next.getId().equals(savedAgentId)
                || until == null
                || effectiveUntil == null
                || now == null
                || !now.isBefore(effectiveUntil);
        return new AgentSession(next.getId(), sessionDeadline(now, sessionMinutes), changed);
    }

    /** Agent for this customer message. Always the open session agent or the company default. */
    @Transactional
    public ChatbotAgent agentForInbound(Tenant tenant, Lead lead) {
        if (tenant == null || lead == null || lead.getTenantId() == null || !tenant.getId().equals(lead.getTenantId())) {
            return null;
        }
        Instant now = Instant.now();
        int sessionMinutes = chatMinutes(tenant);
        boolean continuing = sessionOpen(lead.getChatbotAgentId(), lead.getChatbotAgentUntil(), now)
                || (lead.getChatbotAgentId() != null && lead.getChatbotAgentUntil() == null);
        List<ChatbotAgent> agents = chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId());
        Instant previous = lead.getChatbotAgentUntil() == null && lead.getChatbotAgentId() != null
                ? lastCustomerMessageAt(tenant.getId(), lead.getWaUser()) : null;
        AgentSession next = onCustomerMessage(lead.getChatbotAgentId(), lead.getChatbotAgentUntil(), previous, agents, now, sessionMinutes);
        if (next.agentId != null && !continuing) {
            lead.setChatbotAgentIntroduced(Boolean.FALSE);
        }
        if (next.changed && lead.getId() != null) {
            lead.setChatbotAgentId(next.agentId);
            lead.setChatbotAgentUntil(next.until);
            leadRepository.save(lead);
        }
        return next.agentId == null ? null : findAgent(next.agentId, agents);
    }

    /**
     * Fills a missing deadline from the last customer message.
     * Expired sessions keep their agent id — the next inbound message reopens with the default agent.
     */
    @Transactional
    public void expireAgentSessions(Long tenantId, List<Lead> leads, Instant now) {
        if (tenantId == null || leads == null || now == null) {
            return;
        }
        int sessionMinutes = chatMinutes(tenantId);
        for (int i = 0; i < leads.size(); i++) {
            Lead lead = leads.get(i);
            if (lead == null || lead.getTenantId() == null || !tenantId.equals(lead.getTenantId())) {
                continue;
            }
            if (lead.getChatbotAgentId() != null && lead.getChatbotAgentUntil() == null) {
                Instant previous = lastCustomerMessageAt(tenantId, lead.getWaUser());
                lead.setChatbotAgentUntil(previous == null ? sessionDeadline(now, sessionMinutes) : sessionDeadline(previous, sessionMinutes));
                if (lead.getId() != null) {
                    leadRepository.save(lead);
                }
            }
        }
        expireIdleHandovers(tenantId, leads, now);
    }

    /**
     * Human session ends when the customer has been silent for the company's chat timeout
     * ({@code Tenant.chatSessionMinutes} from User Config). Staff messages do not keep it open.
     */
    static boolean handoverIdleExpired(Instant lastCustomerAt, Instant handoverAt, Instant now, int minutes) {
        if (now == null || minutes < 1) {
            return false;
        }
        Instant anchor = lastCustomerAt != null ? lastCustomerAt : handoverAt;
        if (anchor == null) {
            return false;
        }
        return !now.isBefore(anchor.plus(minutes, ChronoUnit.MINUTES));
    }

    /**
     * Handover stays with staff until they press Resume bot.
     * Customer silence does not hand the chat back to the bot.
     * @return false always — idle time no longer ends a human session
     */
    @Transactional
    public boolean endIdleHandover(Tenant tenant, Lead lead, Instant now) {
        return false;
    }

    /** Ends idle human sessions for one company's leads (dashboard refresh). */
    @Transactional
    public void expireIdleHandovers(Long tenantId, List<Lead> leads, Instant now) {
        if (tenantId == null || leads == null || now == null) {
            return;
        }
        Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
        if (tenant == null) {
            return;
        }
        for (int i = 0; i < leads.size(); i++) {
            Lead lead = leads.get(i);
            if (lead == null || lead.getTenantId() == null || !tenantId.equals(lead.getTenantId())) {
                continue;
            }
            endIdleHandover(tenant, lead, now);
        }
    }

    /** Ends idle human sessions across companies so the bot can answer again. */
    @Scheduled(fixedDelay = 30000L, initialDelay = 60000L)
    @Transactional
    public void expireIdleHandoversJob() {
        Instant now = Instant.now();
        List<Lead> open = leadRepository.findByHandoverTrue();
        for (int i = 0; i < open.size(); i++) {
            Lead lead = open.get(i);
            if (lead == null || lead.getTenantId() == null) {
                continue;
            }
            Tenant tenant = tenantRepository.findById(lead.getTenantId()).orElse(null);
            if (tenant == null) {
                continue;
            }
            endIdleHandover(tenant, lead, now);
        }
    }

    @Transactional
    public Lead assignAgent(Tenant tenant, String waUser, Long agentId) {
        if (agentId == null) {
            throw new IllegalArgumentException("Choose an agent.");
        }
        ChatbotAgent agent = chatbotAgentRepository.findByIdAndTenantId(agentId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Agent not found"));
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found"));
        lead.setChatbotAgentId(agent.getId());
        lead.setChatbotAgentUntil(sessionDeadline(Instant.now(), chatMinutes(tenant)));
        lead.setChatbotAgentIntroduced(Boolean.FALSE);
        return leadRepository.save(lead);
    }

    /** Drafts a staff reply from the company persona. Does not send it. */
    @Transactional
    public Map<String, Object> suggestReply(Tenant tenant, String waUser, Long agentId) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found"));
        String question = latestCustomerQuestion(tenant.getId(), waUser);
        if (question.isEmpty()) {
            throw new IllegalArgumentException("There is no customer message to answer.");
        }
        String replyLocale = localeService.replyLocale(question, tenant.getLocale());
        BookingRequest booking = latestBooking(tenant, waUser);
        List<Promotion> activePromos = activePromotions(tenant);
        boolean asksPromo = asksPromo(question);
        String extra = buildExtraInstructions(tenant, lead, booking, activePromos, asksPromo, replyLocale);
        RagService.AskResult result = ragService.draft(tenant, question, extra, null);
        String text = result.getAnswer() == null ? "" : result.getAnswer().trim();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("text", text);
        out.put("agentId", null);
        out.put("agentName", tenant.getName());
        out.put("waUser", waUser);
        out.put("chatbotAgentUntil", lead.getChatbotAgentUntil() == null ? null : lead.getChatbotAgentUntil().toString());
        return out;
    }

    private Instant lastCustomerMessageAt(Long tenantId, String waUser) {
        if (tenantId == null || waUser == null || waUser.trim().isEmpty()) {
            return null;
        }
        List<ChatLog> logs = chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenantId, waUser);
        for (int i = logs.size() - 1; i >= 0; i--) {
            ChatLog log = logs.get(i);
            if (log == null || log.getCreatedAt() == null) {
                continue;
            }
            String question = log.getQuestion();
            if (question == null) {
                continue;
            }
            String trimmed = question.trim();
            if (trimmed.isEmpty() || "[staff]".equals(trimmed)
                    || MetaSystemEvent.isSystemRow(question, log.getAnswer(), log.getOutcome())) {
                continue;
            }
            return log.getCreatedAt();
        }
        return null;
    }

    private static ChatbotAgent findAgent(Long id, List<ChatbotAgent> companyAgents) {
        if (id == null || companyAgents == null) {
            return null;
        }
        for (int i = 0; i < companyAgents.size(); i++) {
            ChatbotAgent agent = companyAgents.get(i);
            if (agent != null && id.equals(agent.getId())) {
                return agent;
            }
        }
        return null;
    }

    static final class AgentSession {
        final Long agentId;
        final Instant until;
        final boolean changed;

        private AgentSession(Long agentId, Instant until, boolean changed) {
            this.agentId = agentId;
            this.until = until;
            this.changed = changed;
        }
    }

    private String latestCustomerQuestion(Long tenantId, String waUser) {
        List<ChatLog> logs = chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenantId, waUser);
        for (int i = logs.size() - 1; i >= 0; i--) {
            String question = logs.get(i).getQuestion();
            if (question == null) {
                continue;
            }
            String trimmed = question.trim();
            if (trimmed.isEmpty() || "[staff]".equals(trimmed)
                    || MetaSystemEvent.isSystemRow(question, logs.get(i).getAnswer(), logs.get(i).getOutcome())) {
                continue;
            }
            return trimmed;
        }
        return "";
    }

    public HandoverRules handoverRules() {
        return handoverRules;
    }

    public static List<String> missingBookingFields(BookingRequest b) {
        List<String> missing = new ArrayList<String>();
        if (b == null) {
            return new ArrayList<String>(BOOKING_FIELDS);
        }
        if (!validName(b.getName())) missing.add("name");
        if (!PhoneNumbers.valid(b.getPhone())) missing.add("phone");
        if (blank(b.getTreatment())) missing.add("treatment");
        if (blank(b.getPreferredDate())) missing.add("preferredDate");
        if (blank(b.getPreferredTime())) missing.add("preferredTime");
        if (blank(b.getVisitType())) missing.add("visitType");
        return missing;
    }

    /** A name the receptionist can use: at least two letters, in any script. */
    static boolean validName(String name) {
        if (blank(name)) {
            return false;
        }
        int letters = 0;
        String trimmed = name.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isLetter(trimmed.charAt(i))) {
                letters++;
            }
        }
        return letters >= 2;
    }

    /**
     * Phone for a booking: the number the customer gave, else the WhatsApp number they write from.
     * A Facebook conversation id is not a phone number, so that customer has to give one.
     */
    static String bookingPhone(Lead lead) {
        String stated = lead.getPhone();
        if (stated != null && stated.equals(lead.getWaUser())) {
            stated = null;
        }
        String phone = PhoneNumbers.canonical(stated);
        if (phone == null && !facebook(lead)) {
            phone = PhoneNumbers.canonical(lead.getWaUser());
        }
        return phone;
    }

    private static boolean facebook(Lead lead) {
        return lead != null && lead.getChannel() != null && "facebook".equalsIgnoreCase(lead.getChannel().trim());
    }

    /** Staff marked this record as booked or converted. */
    static boolean returning(Lead lead) {
        return lead != null && (lead.isConverted()
                || lead.getStatus() == LeadStatus.BOOKED || lead.getStatus() == LeadStatus.CONVERTED);
    }

    /** Merge profile fields, CRM tags, and lead type. Does not set handover (inbound does). */
    @Transactional
    public Lead enrichLead(Tenant tenant, Lead lead, String text, String emotion) {
        if (MetaSystemEvent.isSystemText(text)) {
            lead.setLastMessageAt(Instant.now());
            return leadRepository.save(lead);
        }
        Map<String, String> extracted = customerProfileExtractor.extract(tenant, text);
        mergeProfile(lead, extracted);
        intakeSettings.applyExtracted(lead, extracted);
        Set<String> tags = crmTagger.tags(text, crmTagger.resolve(tenant.getCrmTagList()));
        lead.setCrmTags(mergeTags(lead.getCrmTags(), tags));

        String reason = intakeSettings.detect(tenant, text, emotion);
        boolean medical = intakeSettings.isMedicalRule(tenant, reason)
                || intakeSettings.isMedicalRule(tenant, lead.getHandoverReason());
        LeadType type = leadQualifier.classify(text, medical || lead.isHandover() && handoverRules.isMedical(lead.getHandoverReason()));
        lead.setLeadType(stronger(lead.getLeadType(), type));
        if (extracted.get("treatment") != null) {
            lead.setInterestTreatment(extracted.get("treatment"));
        }
        lead.setLastMessageAt(Instant.now());
        return leadRepository.save(lead);
    }

    @Transactional
    public Lead markHandover(Tenant tenant, Lead lead, String reason) {
        boolean wasHandover = lead.isHandover();
        lead.setHandover(true);
        lead.setHandoverReason(reason);
        lead.setHandoverAt(Instant.now());
        if (intakeSettings.isMedicalRule(tenant, reason)) {
            lead.setLeadType(LeadType.URGENT);
        }
        lead.setLastMessageAt(Instant.now());
        Lead saved = leadRepository.save(lead);
        if (!wasHandover) {
            java.util.Map<String, Object> data = IntegrationService.leadData(saved);
            data.put("reason", reason);
            data.put("eventKey", saved.getId() + "-" + (saved.getHandoverAt() == null
                    ? System.currentTimeMillis() : saved.getHandoverAt().toEpochMilli()));
            emitIntegration(tenant, "handover.created", data);
        }
        return saved;
    }

    @Transactional
    public Lead setHandover(Tenant tenant, String waUser, boolean active) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found"));
        if (active) {
            lead = markHandover(tenant, lead,
                    lead.getHandoverReason() != null ? lead.getHandoverReason() : HandoverRules.COMPLAINT);
            // Park any open customer line so the thread stays unanswered for staff.
            holdOpenCustomerTurn(tenant, waUser);
            return lead;
        }
        lead.setHandover(false);
        lead.setHandoverReason(null);
        lead.setHandoverAt(null);
        lead.setLastMessageAt(Instant.now());
        Lead saved = leadRepository.save(lead);
        java.util.Map<String, Object> data = IntegrationService.leadData(saved);
        data.put("eventKey", saved.getId() + "-" + System.currentTimeMillis());
        emitIntegration(tenant, "handover.resolved", data);
        return saved;
    }

    /** Empty bot-thinking answers become [held] so handover chats stay visually unanswered. */
    void holdOpenCustomerTurn(Tenant tenant, String waUser) {
        ChatLog open = findHeldCustomerTurn(tenant, waUser);
        if (open == null) {
            return;
        }
        String answer = open.getAnswer() == null ? "" : open.getAnswer().trim();
        if (!answer.isEmpty()) {
            return;
        }
        open.setAnswer(CustomerMessageService.HELD_ANSWER);
        chatLogRepository.save(open);
    }

    /** First conversation page size; earlier turns load only when staff scroll up. */
    public static final int INBOX_PAGE = 30;

    public List<ChatLog> chatHistory(Tenant tenant, String waUser) {
        return hideImportedReplyDuplicates(
                chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), waUser));
    }

    /**
     * Rows imported by conversation sync before outbound-id dedupe: the
     * Page-sent copy of a bot reply (outcome=imported, no question, no
     * tokens) sitting next to the real turn row with identical answer.
     * Hide the imported copy; keep genuine imported history (no twin).
     */
    static List<ChatLog> hideImportedReplyDuplicates(List<ChatLog> rows) {
        if (rows == null || rows.size() < 2) {
            return rows;
        }
        List<ChatLog> out = new ArrayList<ChatLog>();
        // Occurrence-aware: one recorded bot/staff turn hides ONE imported
        // copy. Genuine repeats (same text sent 3x in Business Suite) keep
        // the extra copies instead of collapsing to a single bubble.
        Map<String, Integer> hiddenByAnswer = new LinkedHashMap<String, Integer>();
        for (ChatLog row : rows) {
            boolean importedCopy = row != null && "imported".equals(row.getOutcome())
                    && (row.getQuestion() == null || row.getQuestion().trim().isEmpty())
                    && row.getAnswer() != null && !row.getAnswer().trim().isEmpty();
            if (importedCopy) {
                String mine = normalizeAnswer(row.getAnswer());
                int twins = 0;
                for (ChatLog other : rows) {
                    if (other == row || other == null || "imported".equals(other.getOutcome())
                            || MetaSystemEvent.OUTCOME.equals(other.getOutcome())) {
                        continue;
                    }
                    // Graph body vs stored answer can differ in whitespace /
                    // line breaks; compare normalized. Window is wide because
                    // imported created_at is the Graph send time while the
                    // turn row is stamped when the customer message arrived.
                    if (mine.equals(normalizeAnswer(other.getAnswer()))
                            && row.getCreatedAt() != null && other.getCreatedAt() != null
                            && Math.abs(row.getCreatedAt().getEpochSecond()
                                    - other.getCreatedAt().getEpochSecond()) <= 21600) {
                        twins++;
                    }
                }
                int hidden = hiddenByAnswer.containsKey(mine) ? hiddenByAnswer.get(mine).intValue() : 0;
                if (twins > hidden) {
                    hiddenByAnswer.put(mine, Integer.valueOf(hidden + 1));
                    continue;
                }
            }
            out.add(row);
        }
        return out;
    }

    static String normalizeAnswer(String answer) {
        if (answer == null) {
            return "";
        }
        return answer.replaceFirst("^\\[staff\\]\\s*", "")
                .replaceAll("\\s+", " ").trim();
    }

    public List<ChatLog> inbox(Tenant tenant, String waUser) {
        return recentInbox(tenant, waUser, INBOX_PAGE).getMessages();
    }

    /**
     * Session keys that hold this conversation's rows: the requested key
     * plus the lead's WhatsApp BSUID / lead key alias. Username customers'
     * rows can sit under the BSUID while the session key is the lead's
     * waUser (or the reverse) — loading only one key showed an empty
     * thread for a customer with a real conversation.
     */
    private List<String> inboxKeys(Tenant tenant, String waUser) {
        List<String> keys = new ArrayList<String>();
        if (waUser != null && !waUser.trim().isEmpty()) keys.add(waUser.trim());
        try {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                    .orElse(null);
            if (lead == null && waUser != null) {
                lead = leadRepository.findByTenantIdAndWaBsuid(tenant.getId(), waUser.trim())
                        .orElse(null);
            }
            if (lead != null && RecoveredChatMergeService.isWhatsAppLead(lead)) {
                if (lead.getWaUser() != null && !keys.contains(lead.getWaUser().trim())) {
                    keys.add(lead.getWaUser().trim());
                }
                String bsuid = lead.getWaBsuid() == null ? "" : lead.getWaBsuid().trim();
                if (!bsuid.isEmpty() && !keys.contains(bsuid)) keys.add(bsuid);
            }
        } catch (RuntimeException ignored) {
            // Alias lookup must never break thread loading.
        }
        return keys;
    }

    private List<ChatLog> mergeInboxPages(List<List<ChatLog>> pages, int size) {
        Map<Long, ChatLog> byId = new java.util.LinkedHashMap<Long, ChatLog>();
        for (List<ChatLog> page : pages) {
            if (page == null) continue;
            for (ChatLog row : page) {
                if (row != null && row.getId() != null && !byId.containsKey(row.getId())) {
                    byId.put(row.getId(), row);
                }
            }
        }
        List<ChatLog> found = new ArrayList<ChatLog>(byId.values());
        Collections.sort(found, (a, b) -> Long.compare(
                b.getId() == null ? 0L : b.getId(), a.getId() == null ? 0L : a.getId()));
        return found;
    }

    /** Latest page only — earlier history is fetched with {@link #olderInbox}. */
    public OlderInbox recentInbox(Tenant tenant, String waUser, int limit) {
        int size = limit < 1 || limit > 100 ? INBOX_PAGE : limit;
        List<ChatLog> found;
        if ("orphan:unknown".equals(waUser)) {
            found = chatLogRepository.findOrphansByTenantId(tenant.getId(), PageRequest.of(0, size + 1));
        } else {
            List<List<ChatLog>> pages = new ArrayList<List<ChatLog>>();
            for (String key : inboxKeys(tenant, waUser)) {
                pages.add(chatLogRepository.findByTenantIdAndWaUserOrderByIdDesc(
                        tenant.getId(), key, PageRequest.of(0, size + 1)));
            }
            found = mergeInboxPages(pages, size);
        }
        boolean hasMore = found.size() > size;
        if (hasMore) {
            found = new ArrayList<ChatLog>(found.subList(0, size));
        } else {
            found = new ArrayList<ChatLog>(found);
        }
        Collections.reverse(found);
        return new OlderInbox(hideImportedReplyDuplicates(found), hasMore);
    }

    /** Older chat rows for one company conversation, newest of that page first in the query then reversed to chronological order. */
    public OlderInbox olderInbox(Tenant tenant, String waUser, long beforeId, int limit) {
        int size = limit < 1 || limit > 100 ? INBOX_PAGE : limit;
        List<ChatLog> found;
        if ("orphan:unknown".equals(waUser)) {
            found = chatLogRepository.findOrphansByTenantIdAndIdLessThan(
                    tenant.getId(), Long.valueOf(beforeId), PageRequest.of(0, size + 1));
        } else {
            List<List<ChatLog>> pages = new ArrayList<List<ChatLog>>();
            for (String key : inboxKeys(tenant, waUser)) {
                pages.add(chatLogRepository.findByTenantIdAndWaUserAndIdLessThanOrderByIdDesc(
                        tenant.getId(), key, Long.valueOf(beforeId), PageRequest.of(0, size + 1)));
            }
            found = mergeInboxPages(pages, size);
        }
        boolean hasMore = found.size() > size;
        if (hasMore) {
            found = new ArrayList<ChatLog>(found.subList(0, size));
        } else {
            found = new ArrayList<ChatLog>(found);
        }
        Collections.reverse(found);
        return new OlderInbox(hideImportedReplyDuplicates(found), hasMore);
    }

    public static final class OlderInbox {
        private final List<ChatLog> messages;
        private final boolean hasMore;

        public OlderInbox(List<ChatLog> messages, boolean hasMore) {
            this.messages = messages;
            this.hasMore = hasMore;
        }

        public List<ChatLog> getMessages() {
            return messages;
        }

        public boolean isHasMore() {
            return hasMore;
        }
    }

    public Lead clearHandover(Tenant tenant, String waUser) {
        return setHandover(tenant, waUser, false);
    }

    /**
     * Latest customer turn that never got a bot reply (held during human handover, or empty answer).
     * Used when staff hands the chat back to the bot.
     */
    public ChatLog findHeldCustomerTurn(Tenant tenant, String waUser) {
        if (tenant == null || tenant.getId() == null || waUser == null || waUser.trim().isEmpty()) {
            return null;
        }
        List<ChatLog> logs = chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), waUser.trim());
        for (int i = logs.size() - 1; i >= 0; i--) {
            ChatLog row = logs.get(i);
            if (row == null) {
                continue;
            }
            String q = row.getQuestion();
            if (q == null || q.trim().isEmpty() || "[staff]".equals(q.trim()) || "[promo]".equals(q.trim())
                    || MetaSystemEvent.isSystemRow(q, row.getAnswer(), row.getOutcome())) {
                continue;
            }
            String a = row.getAnswer() == null ? "" : row.getAnswer().trim();
            if (a.isEmpty() || CustomerMessageService.HELD_ANSWER.equals(a)) {
                return row;
            }
            // Already answered — nothing older is waiting.
            return null;
        }
        return null;
    }

    public BookingRequest latestBooking(Tenant tenant, String waUser) {
        return bookingRequestRepository
                .findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), waUser)
                .orElse(null);
    }

    @Transactional
    public Lead staffReply(Tenant tenant, String waUser, String text) {
        return staffReply(tenant, waUser, text, true);
    }

    /**
     * @param learnFromReply false for system-composed staff messages (booking
     *        confirm/reject notices, loyalty stamps): those are not human
     *        corrections and must not become knowledge suggestions.
     */
    @Transactional
    public Lead staffReply(Tenant tenant, String waUser, String text, boolean learnFromReply) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Reply text is required");
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found"));
        if (lead.getTenantId() == null || !lead.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Lead not found");
        }
        if (waUser != null && (waUser.startsWith("fb-comment:") || waUser.startsWith("fb-lead:"))) {
            throw new IllegalStateException(
                    "This Facebook lead came from a Page comment or Lead Ads form and cannot receive a Messenger reply here. Reply on the Page comment, or contact them by phone/WhatsApp.");
        }
        if (waUser != null && waUser.startsWith("ig-comment:")) {
            throw new IllegalStateException(
                    "This Instagram lead came from a post comment and cannot receive a DM reply here. Reply on the Instagram comment in Social Publisher.");
        }
        String sentId = sendOnChannel(tenant, lead, waUser, text.trim());
        ChatLog log = new ChatLog();
        log.setTenantId(tenant.getId());
        log.setWaUser(waUser);
        log.setQuestion("[staff]");
        log.setAnswer("[staff] " + text.trim());
        log.setEmotion("staff");
        log.setCacheHit(false);
        log.setTokensUsed(0);
        log.setDeliveryStatus("mock".equals(sentId) ? "mock" : "sent");
        if (sentId != null && !"mock".equals(sentId)) {
            log.setOutboundExternalId(sentId);
        }
        if ("mock".equals(sentId)) {
            log.setDeliveryError("Mock Meta is enabled on the server (APP_MOCK_META=true); message was not delivered.");
        }
        chatLogRepository.save(log);
        // Learn from the human's answer: capture question + staff reply as a
        // reviewable knowledge suggestion (owner approves before it is used).
        try {
            if (learnFromReply) {
                correctionLearningService.captureStaffReply(tenant, waUser, text.trim());
            }
        } catch (RuntimeException e) {
            ConversationService.log.warn("Correction capture failed for {}: {}", waUser, e.getMessage());
        }
        // Keyword/medical handover already set lead.handover — that is not a model loss.
        // Only a voluntary staff step-in while the bot was still handling the chat counts.
        boolean voluntaryTakeover = !lead.isHandover();
        if (voluntaryTakeover) {
            routeScoreService.recordStaffTakeover(tenant, waUser);
            return markHandover(tenant, lead, HandoverRules.COMPLAINT);
        }
        lead.setLastMessageAt(Instant.now());
        return leadRepository.save(lead);
    }

    /**
     * Send on the lead's own channel. A Facebook PSID / Instagram IGSID must
     * never fall through to WhatsApp; unknown ids fail loudly instead.
     */
    String sendOnChannel(Tenant tenant, Lead lead, String waUser, String text) {
        String channel = ChannelRouting.resolve(lead, waUser);
        if (ChannelRouting.INSTAGRAM.equals(channel)) {
            return facebookMessengerService.sendToInstagram(tenant, waUser, text);
        }
        if (ChannelRouting.FACEBOOK.equals(channel)) {
            return facebookMessengerService.sendToCompany(tenant, waUser, text);
        }
        if (ChannelRouting.WHATSAPP.equals(channel)) {
            String target = waUser;
            if (RecoveredChatMergeService.isRecoveredKey(target)
                    && (lead == null || lead.getWaBsuid() == null
                        || lead.getWaBsuid().trim().isEmpty())) {
                throw new IllegalStateException(
                        "This customer uses a WhatsApp username and no identity is linked yet. "
                        + "Ask them to send one more WhatsApp message, then reply.");
            }
            if (!com.clinicbot.util.WhatsAppIdentity.isBsuid(target)
                    && com.clinicbot.util.PhoneNumbers.canonical(target) == null
                    && lead != null && lead.getWaBsuid() != null
                    && !lead.getWaBsuid().trim().isEmpty()) {
                target = lead.getWaBsuid().trim();
            }
            return metaWhatsAppService.sendText(clinicPhoneNumberId(tenant), target, text);
        }
        if (ChannelRouting.WEBSITE.equals(channel)) {
            // No external provider: the staff line is stored as a ChatLog and the
            // embeddable widget / booking page polls it back to the visitor.
            return "web";
        }
        throw new IllegalStateException(
                "Cannot tell which channel this customer is on, so the reply was not sent. "
                        + "Reconnect the channel or reply in Meta Business Suite.");
    }

    /** Record outbound delivery outcome on the saved reply row (portal shows it). */
    public void markDelivery(ChatLog turn, String status, String error) {
        markDelivery(turn, status, error, null);
    }

    public void markDelivery(ChatLog turn, String status, String error, String outboundExternalId) {
        if (turn == null || turn.getId() == null) {
            return;
        }
        try {
            ChatLog row = chatLogRepository.findById(turn.getId()).orElse(turn);
            row.setDeliveryStatus(status);
            row.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(error));
            if (outboundExternalId != null && !"mock".equals(outboundExternalId)) {
                row.setOutboundExternalId(outboundExternalId);
                turn.setOutboundExternalId(outboundExternalId);
            }
            chatLogRepository.save(row);
            turn.setDeliveryStatus(status);
            turn.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(error));
        } catch (RuntimeException e) {
            log.warn("Delivery status save failed: {}", e.getMessage());
        }
    }

    /** Stamp the provider message id on the turn so sync/webhook dedupe by mid. */
    public void markExternalId(ChatLog turn, String externalId) {
        if (turn == null || externalId == null || externalId.trim().isEmpty()) {
            return;
        }
        turn.setExternalId(externalId.trim());
        chatLogRepository.save(turn);
    }

    /**
     * Store a Meta system/call event as a centred system line. No bot reply,
     * no profile extraction, no intake/booking side effects.
     */
    public ChatLog storeSystemEvent(Tenant tenant, String waUser, String body, String externalId) {
        if (tenant == null || waUser == null || waUser.trim().isEmpty()
                || body == null || body.trim().isEmpty()) {
            return null;
        }
        ChatLog row = new ChatLog();
        row.setTenantId(tenant.getId());
        row.setWaUser(waUser.trim());
        row.setQuestion(MetaSystemEvent.QUESTION_MARKER);
        row.setAnswer(body.trim());
        row.setEmotion("neutral");
        row.setOutcome(MetaSystemEvent.OUTCOME);
        if (externalId != null && !externalId.trim().isEmpty()) {
            row.setExternalId(externalId.trim());
        }
        row.setCreatedAt(Instant.now());
        return chatLogRepository.save(row);
    }

    public boolean hasExternalMessage(Long tenantId, String externalId) {
        return tenantId != null && externalId != null && !externalId.trim().isEmpty()
                && chatLogRepository.existsByTenantIdAndExternalId(tenantId, externalId.trim());
    }

    /** Re-send a reply Meta rejected. Returns updated row; throws with Meta reason on failure. */
    @Transactional
    public ChatLog retryDelivery(Tenant tenant, Long chatLogId) {
        ChatLog row = chatLogRepository.findById(chatLogId)
                .orElseThrow(() -> new IllegalArgumentException("Message not found"));
        if (row.getTenantId() == null || !tenant.getId().equals(row.getTenantId())) {
            throw new IllegalArgumentException("Message not found");
        }
        String answer = row.getAnswer() == null ? "" : row.getAnswer().trim();
        if (answer.startsWith("[staff]")) {
            answer = answer.substring("[staff]".length()).trim();
        }
        if (answer.isEmpty() || CustomerMessageService.HELD_ANSWER.equals(answer)) {
            throw new IllegalArgumentException("Nothing to resend");
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), row.getWaUser()).orElse(null);
        // Old bubble from the pre-username recovered thread: merge it into
        // the real lead first so retry sends to the linked BSUID recipient
        // instead of failing with Meta #100 "parameter to is required".
        if (lead != null && RecoveredChatMergeService.isRecoveredKey(row.getWaUser())
                && recoveredChatMergeService != null) {
            try {
                if (recoveredChatMergeService.mergeRecovered(lead)) {
                    row = chatLogRepository.findById(chatLogId).orElse(row);
                    lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), row.getWaUser())
                            .orElse(lead);
                }
            } catch (RuntimeException ex) {
                log.warn("Recovered merge before retry failed: {}", ex.getMessage());
            }
        }
        if (RecoveredChatMergeService.isRecoveredKey(row.getWaUser())
                && (lead == null || lead.getWaBsuid() == null || lead.getWaBsuid().trim().isEmpty())
                && (lead == null || lead.getPhone() == null || lead.getPhone().trim().isEmpty())) {
            String who = lead != null && lead.getWaUsername() != null
                    ? "@" + lead.getWaUsername() : "This customer";
            throw new IllegalStateException(who + " uses a WhatsApp username and no "
                    + "number/identity is linked yet. Ask them to send one more WhatsApp "
                    + "message, then retry — the reply will go to their username.");
        }
        try {
            String sentId = sendOnChannel(tenant, lead, row.getWaUser(), answer);
            row.setDeliveryStatus("mock".equals(sentId) ? "mock" : "sent");
            if (sentId != null && !"mock".equals(sentId)) {
                row.setOutboundExternalId(sentId);
            }
            row.setDeliveryError("mock".equals(sentId)
                    ? "Mock Meta is enabled on the server (APP_MOCK_META=true); message was not delivered." : null);
        } catch (RuntimeException e) {
            row.setDeliveryStatus("failed");
            row.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(e.getMessage()));
            chatLogRepository.save(row);
            throw e;
        }
        return chatLogRepository.save(row);
    }

    public String clinicPhoneNumberId(Tenant tenant) {
        if (tenant.getMetaPhoneNumberId() != null && !tenant.getMetaPhoneNumberId().trim().isEmpty()) {
            return tenant.getMetaPhoneNumberId().trim();
        }
        if (tenant.getWhatsappFrom() != null && !tenant.getWhatsappFrom().trim().isEmpty()) {
            return tenant.getWhatsappFrom().trim();
        }
        throw new IllegalStateException("Clinic Meta phone_number_id is not configured");
    }

    public Map<String, String> extractProfile(String text) {
        return customerProfileExtractor.extract(text);
    }

    public boolean asksPromo(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        // Do not treat bare "trial" / "first trial" as promo-only — those often match menu list prices in knowledge.
        // "What product/service is included?" after an offer is a promo-detail
        // follow-up: it needs the verified list, not "do not mention promotions".
        return Keywords.any(t, "promo", "promotion", "promosi", "discount", "diskaun",
                "offer", "tawaran", "package deal", "special price")
                || OfferDetailAsk.isDetailAsk(text);
    }

    /** True when the customer is asking for a fee / how much (knowledge menu price, not only promos). */
    public boolean asksPrice(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t, "price", "prices", "harga", "berapa", "how much", "cost", "fee", "fees",
                "rm", "ringgit", "报价", "多少钱", "几多钱");
    }

    public List<Promotion> activePromotions(Tenant tenant) {
        LocalDate today = LocalDate.now();
        List<Promotion> out = new ArrayList<Promotion>();
        for (Promotion p : promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (p.runsOn(today)) {
                out.add(p);
            }
        }
        return out;
    }

    public String promoCheckLine(Tenant tenant) {
        return promoCheckLine(tenant, tenant.getLocale());
    }

    public String promoCheckLine(Tenant tenant, String locale) {
        String line = localeService.msg("promo.check", localeCode(tenant, locale));
        if (line == null || line.equals("promo.check")) {
            return "Let me check the latest promotion for you.";
        }
        return line;
    }

    public String customerHandoverMessage(Tenant tenant, String reason) {
        return customerHandoverMessage(tenant, reason, tenant.getLocale());
    }

    public String customerHandoverMessage(Tenant tenant, String reason, String locale) {
        String key = "handover.general";
        if (HandoverRules.EMERGENCY.equals(reason)) {
            key = "handover.emergency";
        } else if (HandoverRules.PREGNANCY.equals(reason)) {
            key = "handover.pregnancy";
        } else if (handoverRules.isMedical(reason)) {
            key = "handover.medical";
        }
        return localeService.msg(key, localeCode(tenant, locale));
    }

    public String bookingReceivedMessage(Tenant tenant) {
        return bookingReceivedMessage(tenant, tenant.getLocale());
    }

    public String bookingReceivedMessage(Tenant tenant, String locale) {
        String line = localeService.msg("booking.received", localeCode(tenant, locale));
        if (line == null || line.equals("booking.received")) {
            return "I've noted your booking request. Our team will confirm the appointment with you here shortly — the slot is not confirmed yet.";
        }
        return line;
    }

    /** Short clock label for a confirmed slot, or null when the booking is not booked. */
    public String bookedSlotLabel(BookingRequest booking) {
        if (booking == null || !BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            return null;
        }
        String label = bookingAvailabilityService.formatSlot(booking.getSlotStart());
        return label == null || label.isEmpty() ? null : label;
    }

    public String bookingConfirmedMessage(Tenant tenant, String locale, Instant slotStart) {
        String when = bookingAvailabilityService.formatSlot(slotStart);
        String line = localeService.msg("booking.confirmed", localeCode(tenant, locale));
        if (line == null || line.equals("booking.confirmed")) {
            line = "Sure! {slot} is free. Booked for you.";
        }
        return line.replace("{slot}", when);
    }

    public boolean skipCache(boolean asksPromo, boolean bookingInPlay, Lead lead) {
        if (asksPromo || bookingInPlay) {
            return true;
        }
        return lead != null && (blank(lead.getName()) || blank(lead.getVisitType()));
    }

    public void notifyStaff(Tenant tenant, String body) {
        sendReceptionistAlert(tenant, body);
    }

    public boolean sendReceptionistAlert(Tenant tenant, String body) {
        String dest = tenant.getReceptionistWhatsapp();
        if (dest == null || dest.trim().isEmpty()) {
            return false;
        }
        try {
            metaWhatsAppService.sendText(clinicPhoneNumberId(tenant), dest.trim(), body);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Transactional
    public BookingRequest syncBooking(Tenant tenant, Lead lead, String question, Map<String, String> extracted) {
        return syncBooking(tenant, lead, question, extracted, false);
    }

    /**
     * The customer already wrote the booking in this message. Capture what they stated,
     * put it on the booking list, and leave confirmation to the team.
     */
    @Transactional
    public BookingRequest acceptDirectBooking(Tenant tenant, Lead lead, String question) {
        return syncBooking(tenant, lead, question, null, true);
    }

    /**
     * The customer named a day and time, or said yes to the booking.
     * The request is listed for the team even when they did not use the word book.
     */
    @Transactional
    public BookingRequest recordStatedBooking(Tenant tenant, Lead lead, String question) {
        BookingRequest booking = syncBooking(tenant, lead, question, null, true, true);
        if (lead != null && lead.getStatus() != LeadStatus.BOOKED && lead.getStatus() != LeadStatus.CONVERTED) {
            lead.setStatus(LeadStatus.BOOKING_REQUESTED);
            leadRepository.save(lead);
        }
        return booking;
    }

    /** Puts earlier booking interest onto the booking list when no request row was saved. */
    @Transactional
    public void ensureListedBookings(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return;
        }
        if (bookingExpiryService != null) {
            bookingExpiryService.expireStale(tenant.getId(), Instant.now());
        }
        dedupeOpenBookings(tenant);
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        for (int i = 0; i < leads.size(); i++) {
            Lead lead = leads.get(i);
            if (lead == null || lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) {
                continue;
            }
            if (bookingRequestRepository.findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(
                    tenant.getId(), lead.getWaUser()).isPresent()) {
                continue;
            }
            boolean requested = lead.getStatus() == LeadStatus.BOOKING_REQUESTED;
            boolean stated = !blank(lead.getPreferredDay()) && !blank(lead.getPreferredTime());
            if (!requested && !stated) {
                continue;
            }
            // Never resurrect a past / inside-2h preference as a waiting row.
            if (bookingAvailabilityService.preferenceTooSoon(
                    lead.getPreferredDay(), lead.getPreferredTime(), Instant.now())) {
                continue;
            }
            recordStatedBooking(tenant, lead, lead.getPreferredSlot());
        }
    }

    @Transactional
    public BookingRequest confirmByTeam(Tenant tenant, Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking is required.");
        }
        BookingRequest booking = bookingRequestRepository.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("Booking not found."));
        if (booking.getTenantId() == null || !booking.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Booking not found.");
        }
        if (BookingRequest.REJECTED.equals(booking.getStatus())) {
            throw new IllegalArgumentException("This booking request was rejected.");
        }
        if (BookingRequest.EXPIRED.equals(booking.getStatus())) {
            throw new IllegalArgumentException(
                    "This booking request expired. Ask the customer for a new time at least 2 hours from now.");
        }
        if (BookingRequest.SUPERSEDED.equals(booking.getStatus())) {
            throw new IllegalArgumentException("This duplicate request was merged into the kept request.");
        }
        boolean wasConfirmed = BookingRequest.CONFIRMED.equals(booking.getStatus());
        // Repair a slot that contradicts the customer's explicit requested
        // date/time (2026-12-23 bug: "Wed 2026-12-27 2pm" was held/confirmed
        // as today Wed 12pm). Explicit reschedule updates the preferred
        // fields too, so it is never undone by this.
        BookingAvailabilityService.ParsedHint requested = bookingAvailabilityService.parseDetail(
                booking.getPreferredDate(), booking.getPreferredTime(),
                java.time.LocalDate.now(BookingAvailabilityService.ZONE));
        if (requested != null && requested.explicitDate && requested.explicitTime) {
            Instant exact = requested.dateTime.atZone(BookingAvailabilityService.ZONE).toInstant();
            if (!exact.equals(booking.getSlotStart())) {
                if (bookingAvailabilityService.slotTaken(tenant.getId(), exact, booking.getId())) {
                    throw new IllegalArgumentException(
                            "The requested slot " + bookingAvailabilityService.formatSlot(exact)
                                    + " is already taken. Reschedule explicitly to another time.");
                }
                booking.setSlotStart(exact);
                BookingCalendarService.DurationPlan repairPlan = bookingCalendarService == null ? null
                        : bookingCalendarService.durationPlan(tenant, booking.getTreatment());
                int repairMinutes = repairPlan != null && repairPlan.known ? repairPlan.durationMinutes : 30;
                booking.setSlotEnd(exact.plusSeconds(repairMinutes * 60L));
                booking.setDurationMinutes(Integer.valueOf(repairMinutes));
                if (repairPlan != null) {
                    booking.setServiceId(repairPlan.firstServiceId());
                    booking.setServiceIds(repairPlan.serviceIdsCsv());
                }
                booking.setRemindedAt(null);
                if (BookingRequest.CONFIRMED.equals(booking.getStatus())) {
                    booking = bookingRequestRepository.save(booking);
                    if (googleCalendarService != null) {
                        googleCalendarService.pushEvent(tenant, booking);
                        booking = bookingRequestRepository.save(booking);
                    }
                    return booking;
                }
            }
        }
        if (!BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            if (booking.getSlotStart() == null) {
                if (bookingCalendarService != null && bookingCalendarService.enabled(tenant)) {
                    BookingCalendarService.DurationPlan plan =
                            bookingCalendarService.durationPlan(tenant, booking.getTreatment());
                    Long serviceId = booking.getServiceId() != null ? booking.getServiceId()
                            : plan.firstServiceId();
                    Instant slot = plan.known ? bookingCalendarService.resolveRealSlot(tenant,
                            booking.getPreferredDate(), booking.getPreferredTime(), serviceId,
                            booking.getResourceId(), booking.getBranchId(), plan) : null;
                    if (slot != null) {
                        bookingCalendarService.holdSlot(tenant, booking, slot, serviceId,
                                booking.getResourceId(), booking.getBranchId(), plan, false);
                    }
                } else {
                    Instant slot = bookingAvailabilityService.resolveSlot(
                            tenant, booking.getPreferredDate(), booking.getPreferredTime());
                    if (slot != null) {
                        booking.setSlotStart(slot);
                    }
                }
            }
            booking.setStatus(BookingRequest.CONFIRMED);
            booking.setHoldExpiresAt(null);
            if (booking.getSentAt() == null) {
                booking.setSentAt(Instant.now());
            }
            booking = bookingRequestRepository.save(booking);
            if (googleCalendarService != null) {
                googleCalendarService.pushEvent(tenant, booking);
                booking = bookingRequestRepository.save(booking);
            }
        }
        if (!wasConfirmed && BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), booking.getWaUser()).orElse(null);
            emitIntegration(tenant, "booking.confirmed", IntegrationService.bookingData(booking, lead));
        }
        return booking;
    }

    /** Team declines a waiting request. Confirmed appointments stay confirmed. */
    @Transactional
    public BookingRequest rejectByTeam(Tenant tenant, Long bookingId) {
        BookingRequest booking = teamBooking(tenant, bookingId);
        if (BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            throw new IllegalArgumentException("This booking is already confirmed.");
        }
        if (!BookingRequest.REJECTED.equals(booking.getStatus())) {
            booking.setStatus(BookingRequest.REJECTED);
            booking.setSlotStart(null);
            booking.setSlotEnd(null);
            booking.setHoldExpiresAt(null);
            booking = bookingRequestRepository.save(booking);
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), booking.getWaUser()).orElse(null);
            if (lead != null && lead.getStatus() == LeadStatus.BOOKING_REQUESTED) {
                lead.setStatus(LeadStatus.INTERESTED);
                leadRepository.save(lead);
            }
        }
        return booking;
    }

    private BookingRequest teamBooking(Tenant tenant, Long bookingId) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking is required.");
        }
        BookingRequest booking = bookingRequestRepository.findById(bookingId)
                .orElseThrow(() -> new IllegalArgumentException("Booking not found."));
        if (booking.getTenantId() == null || !booking.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Booking not found.");
        }
        return booking;
    }

    public String bookingTeamConfirmedMessage(Tenant tenant, String locale, BookingRequest booking) {
        String when = booking == null ? "" : bookingAvailabilityService.formatSlot(booking.getSlotStart());
        if (when == null || when.isEmpty()) {
            String day = booking == null ? "" : safe(booking.getPreferredDate());
            String time = booking == null ? "" : safe(booking.getPreferredTime());
            when = (day + " " + time).trim();
            if ("- -".equals(when) || "-".equals(when)) {
                when = "";
            }
        }
        String line = localeService.msg("booking.teamConfirmed", localeCode(tenant, locale));
        if (line == null || line.equals("booking.teamConfirmed")) {
            line = when.isEmpty()
                    ? "Our team confirmed your booking request."
                    : "Our team confirmed your booking for {slot}.";
        }
        return line.replace("{slot}", when);
    }

    public String bookingTeamRejectedMessage(Tenant tenant, String locale, BookingRequest booking) {
        String when = booking == null ? "" : bookingAvailabilityService.formatSlot(booking.getSlotStart());
        if (when == null || when.isEmpty()) {
            String day = booking == null ? "" : safe(booking.getPreferredDate());
            String time = booking == null ? "" : safe(booking.getPreferredTime());
            when = (day + " " + time).trim();
            if ("- -".equals(when) || "-".equals(when)) {
                when = "";
            }
        }
        String line = localeService.msg("booking.teamRejected", localeCode(tenant, locale));
        if (line == null || line.equals("booking.teamRejected")) {
            line = when.isEmpty()
                    ? "Sorry, that time is not available. Please send another day or time if you still want to come in."
                    : "Sorry, {slot} is not available. Please send another day or time if you still want to come in.";
        }
        if (when.isEmpty()) {
            return line.replace("{slot}", "that time");
        }
        return line.replace("{slot}", when);
    }

    @Transactional
    BookingRequest syncBooking(Tenant tenant, Lead lead, String question, Map<String, String> extracted,
                               boolean awaitTeam) {
        return syncBooking(tenant, lead, question, extracted, awaitTeam, false);
    }

    BookingRequest syncBooking(Tenant tenant, Lead lead, String question, Map<String, String> extracted,
                               boolean awaitTeam, boolean force) {
        if (!force && !leadQualifier.wantsBooking(question) && !hasOpenBooking(tenant, lead.getWaUser())) {
            return null;
        }
        String treatmentHint = extracted != null && !blank(extracted.get("treatment"))
                ? extracted.get("treatment") : lead.getInterestTreatment();
        // One pending request per tenant + lead + treatment: a repeat booking
        // message updates the waiting row instead of creating another one.
        // (Previously a SENT_TO_RECEPTIONIST row forced a new row every time,
        // so each follow-up message duplicated the CRM waiting list.)
        BookingRequest booking = findOpenBooking(tenant, lead.getWaUser(), treatmentHint);
        boolean reusedWaiting = booking != null
                && BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus());
        if (booking == null) {
            BookingRequest latest = bookingRequestRepository
                    .findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), lead.getWaUser())
                    .orElse(null);
            if (!force && !leadQualifier.wantsBooking(question)) {
                return latest;
            }
            booking = new BookingRequest();
            booking.setTenantId(tenant.getId());
            booking.setWaUser(lead.getWaUser());
            booking.setBranchId(lead.getBranchId());
            booking.setStatus(BookingRequest.COLLECTING);
        }
        String beforeTreatment = booking.getTreatment();
        String beforeDate = booking.getPreferredDate();
        String beforeTime = booking.getPreferredTime();
        String beforePhone = booking.getPhone();
        String previousPhone = booking.getPhone();
        applyExtracted(booking, extracted);
        String phone = extracted == null ? null : PhoneNumbers.canonical(extracted.get("phone"));
        if (phone == null) {
            phone = bookingPhone(lead);
        }
        boolean conversationId = facebook(lead) && previousPhone != null && previousPhone.equals(lead.getWaUser());
        if (phone == null && !conversationId) {
            phone = PhoneNumbers.canonical(previousPhone);
        }
        booking.setPhone(phone);
        if (!validName(booking.getName()) && validName(lead.getName())) {
            booking.setName(lead.getName().trim());
        }
        if (booking.getLeadId() == null || phone == null || !phone.equals(previousPhone)) {
            linkCustomer(tenant, lead, booking);
        }
        if (blank(booking.getIc()) && !blank(lead.getIc())) {
            booking.setIc(IntakeSettingsService.clipIc(lead.getIc()));
        }
        if (blank(booking.getVisitType()) && !blank(lead.getVisitType())) {
            booking.setVisitType(lead.getVisitType());
        }
        if (!blank(lead.getInterestTreatment())
                && (blank(booking.getTreatment())
                        || normalizeTreatment(lead.getInterestTreatment())
                                .equals(normalizeTreatment(booking.getTreatment())))) {
            booking.setTreatment(lead.getInterestTreatment());
        }
        if (!blank(lead.getPreferredDay())) {
            booking.setPreferredDate(lead.getPreferredDay());
        }
        if (!blank(lead.getPreferredTime())) {
            booking.setPreferredTime(lead.getPreferredTime());
        }
        List<IntakeSettingsService.Question> questions = intakeSettings.questions(tenant);
        Map<String, String> answers = answerValues(lead, questions);
        applyKnownColumns(booking, answers);
        booking.setAnswers(BookingAnswers.write(questions, answers));
        booking = bookingRequestRepository.save(booking);

        boolean tooSoon = bookingAvailabilityService.preferenceTooSoon(
                booking.getPreferredDate(), booking.getPreferredTime(), Instant.now());
        boolean ready = !tooSoon && bookingReady(questions, answers, booking);
        boolean collecting = BookingRequest.COLLECTING.equals(booking.getStatus());
        boolean materialChange = !sameText(beforeTreatment, booking.getTreatment())
                || !sameText(beforeDate, booking.getPreferredDate())
                || !sameText(beforeTime, booking.getPreferredTime())
                || !sameText(beforePhone, booking.getPhone());
        if (!tooSoon && ((collecting && (ready || awaitTeam)) || (reusedWaiting && materialChange))) {
            boolean ownNumber = !facebook(lead) && PhoneNumbers.same(booking.getPhone(), lead.getWaUser());
            Instant slot = null;
            boolean calendarOn = bookingCalendarService != null && bookingCalendarService.enabled(tenant);
            BookingCalendarService.DurationPlan durationPlan = calendarOn
                    ? bookingCalendarService.durationPlan(tenant, booking.getTreatment()) : null;
            boolean unknownDuration = calendarOn && (durationPlan == null || !durationPlan.known);
            if (calendarOn && !unknownDuration) {
                // Capacity available: reserve under lock. Full/clash or unknown
                // duration: no promise, request goes to team for alternative.
                Long serviceId = durationPlan.firstServiceId();
                slot = bookingCalendarService.resolveRealSlot(tenant,
                        booking.getPreferredDate(), booking.getPreferredTime(), serviceId, null,
                        booking.getBranchId(), durationPlan);
                if (slot != null && !bookingCalendarService.holdSlot(tenant, booking, slot, serviceId, null,
                        booking.getBranchId(), durationPlan, false)) {
                    slot = null;
                    booking.setSlotStart(null);
                    booking.setSlotEnd(null);
                    booking.setHoldExpiresAt(null);
                }
            }
            if (unknownDuration) {
                booking.setSlotStart(null);
                booking.setSlotEnd(null);
                booking.setHoldExpiresAt(null);
                booking.setDurationMinutes(null);
            }
            boolean confirmed = calendarOn && slot != null && ready
                    && bookingCalendarService.autoBookIfAvailable(tenant);
            if (confirmed) {
                booking.setStatus(BookingRequest.CONFIRMED);
                booking.setHoldExpiresAt(null);
            } else {
                // Calendar off: team-confirm preference flow, never promise a slot.
                // Calendar on: slot is held (not confirmed) until the team confirms.
                booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
                if (!calendarOn) {
                    booking.setSlotStart(null);
                    booking.setSlotEnd(null);
                    booking.setHoldExpiresAt(null);
                }
            }
            String headline = confirmed
                    ? "CONFIRMED booking · " + bookingAvailabilityService.formatSlot(slot) + "\n"
                    : slot != null
                    ? "Booking request (slot held, not confirmed) · " + bookingAvailabilityService.formatSlot(slot) + "\n"
                    : unknownDuration
                    ? "Booking request (duration unknown — team to check service/duration and confirm; do not promise slot)\n"
                    : calendarOn
                    ? "Booking request (requested slot full/unavailable — team to confirm alternative or manual override; customer told team will confirm)\n"
                    : "Booking request (not confirmed)\n";
            String body = headline
                    + "Customer: " + lead.getWaUser() + "\n"
                    + "Record: " + (BookingRequest.CUSTOMER_EXISTING.equals(booking.getCustomerType())
                            ? "existing customer" : "new customer") + linkedRecordNote(lead, booking) + "\n"
                    + "Name: " + safe(booking.getName()) + "\n"
                    + "Phone: " + safe(booking.getPhone()) + (ownNumber ? "" : " (typed in chat, not verified)") + "\n"
                    + answerLines(booking);
            if (sendReceptionistAlert(tenant, body)) {
                booking.setNotifiedVia("whatsapp");
            } else {
                booking.setNotifiedVia("dashboard");
            }
            boolean firstSend = booking.getSentAt() == null;
            booking.setSentAt(Instant.now());
            booking = bookingRequestRepository.save(booking);
            if (firstSend) {
                emitIntegration(tenant, "booking.created", IntegrationService.bookingData(booking, lead));
                if (confirmed) {
                    emitIntegration(tenant, "booking.confirmed", IntegrationService.bookingData(booking, lead));
                }
            }
            if (confirmed && googleCalendarService != null) {
                googleCalendarService.pushEvent(tenant, booking);
                booking = bookingRequestRepository.save(booking);
            }
            routeScoreService.recordBookingWin(tenant, lead.getWaUser());
        }
        return booking;
    }

    /**
     * Ties the booking to a customer record and notes whether the company already knows them.
     * The phone decides: the sender's own WhatsApp number keeps this conversation's record,
     * a number already stored on another record links to that record, and an unknown number
     * stays on this conversation's record.
     * "existing" means a matching record is marked booked or converted, or has an earlier
     * booking request that reached the receptionist.
     */
    private void linkCustomer(Tenant tenant, Lead lead, BookingRequest booking) {
        Long tenantId = tenant.getId();
        String phone = booking.getPhone();
        boolean ownNumber = phone != null && !facebook(lead) && phone.equals(PhoneNumbers.canonical(lead.getWaUser()));
        List<Lead> others = phone == null
                ? new ArrayList<Lead>()
                : leadsWithPhone(tenantId, phone, lead.getId());

        Lead linked = lead;
        if (!ownNumber && !others.isEmpty()) {
            linked = others.get(0);
        }
        booking.setLeadId(linked.getId());

        List<Lead> proven = new ArrayList<Lead>();
        proven.add(lead);
        if (ownNumber) {
            proven.addAll(others);
        }
        boolean provenHistory = hasHistory(tenantId, proven, ownNumber ? phone : null);
        boolean existing = provenHistory || (!ownNumber && hasHistory(tenantId, others, phone));
        booking.setCustomerType(existing ? BookingRequest.CUSTOMER_EXISTING : BookingRequest.CUSTOMER_NEW);

        // Only history proven by the conversation itself may change what the bot says.
        // A phone typed into the chat could be someone else's number.
        if (provenHistory && blank(lead.getVisitType())) {
            lead.setVisitType("existing");
            leadRepository.save(lead);
        }
    }

    /** Other records of this company that carry the phone, oldest first. */
    private List<Lead> leadsWithPhone(Long tenantId, String phone, Long exceptLeadId) {
        List<Long> ids = new ArrayList<Long>();
        for (Object[] row : leadRepository.findContactsByTenantId(tenantId)) {
            Long id = (Long) row[0];
            if (id == null || id.equals(exceptLeadId)) {
                continue;
            }
            String waUser = (String) row[1];
            String stored = (String) row[2];
            boolean viaFacebook = row[3] != null && "facebook".equalsIgnoreCase(String.valueOf(row[3]).trim());
            boolean match = !viaFacebook && phone.equals(PhoneNumbers.canonical(waUser));
            if (!match && stored != null && !stored.equals(waUser)) {
                match = phone.equals(PhoneNumbers.canonical(stored));
            }
            if (match) {
                ids.add(id);
            }
        }
        List<Lead> out = new ArrayList<Lead>();
        if (ids.isEmpty()) {
            return out;
        }
        out.addAll(leadRepository.findAllById(ids));
        Collections.sort(out, new java.util.Comparator<Lead>() {
            @Override
            public int compare(Lead a, Lead b) {
                Instant left = a.getCreatedAt() == null ? Instant.MAX : a.getCreatedAt();
                Instant right = b.getCreatedAt() == null ? Instant.MAX : b.getCreatedAt();
                return left.compareTo(right);
            }
        });
        return out;
    }

    private boolean hasHistory(Long tenantId, List<Lead> leads, String phone) {
        List<String> waUsers = new ArrayList<String>();
        for (int i = 0; i < leads.size(); i++) {
            if (returning(leads.get(i))) {
                return true;
            }
            if (!blank(leads.get(i).getWaUser())) {
                waUsers.add(leads.get(i).getWaUser());
            }
        }
        if (!waUsers.isEmpty() && bookingRequestRepository.countByTenantIdAndStatusAndWaUserIn(
                tenantId, BookingRequest.SENT_TO_RECEPTIONIST, waUsers) > 0) {
            return true;
        }
        return phone != null && bookingRequestRepository.countByTenantIdAndStatusAndPhoneIn(
                tenantId, BookingRequest.SENT_TO_RECEPTIONIST, PhoneNumbers.storedForms(phone)) > 0;
    }

    private String linkedRecordNote(Lead lead, BookingRequest booking) {
        if (booking.getLeadId() == null || booking.getLeadId().equals(lead.getId())) {
            return "";
        }
        Lead linked = leadRepository.findById(booking.getLeadId()).orElse(null);
        if (linked == null) {
            return "";
        }
        return " (phone matches " + safe(linked.getName()) + ", " + safe(linked.getWaUser()) + ")";
    }

    /** Real available slots for the bot prompt, only when the calendar is enabled. */
    String calendarPromptLine(Tenant tenant, BookingRequest booking) {
        if (bookingCalendarService == null || !bookingCalendarService.enabled(tenant)) {
            return "Availability is confirmed by the team first — collect preferred day/time, "
                    + "never promise or confirm a slot yourself.\n";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Real calendar availability (Asia/Kuala_Lumpur). Offer only these slots, never invent others: ");
        int shown = 0;
        BookingCalendarService.DurationPlan plan = booking == null ? null
                : bookingCalendarService.durationPlan(tenant, booking.getTreatment());
        if (plan != null && !plan.known) {
            return "Treatment duration is not in the booking service menu. Do not auto-book or promise a slot; "
                    + "collect preferred day/time and tell the customer our team will check and confirm.\n";
        }
        Long serviceId = plan == null ? null : plan.firstServiceId();
        Long branchId = booking == null ? null : booking.getBranchId();
        for (int d = 0; d < 7 && shown < 8; d++) {
            java.time.LocalDate date = java.time.LocalDate.now(BookingCalendarService.ZONE).plusDays(d);
            for (Instant slot : bookingCalendarService.availableSlots(tenant, date, serviceId, null, branchId, plan)) {
                if (shown >= 8) break;
                if (shown > 0) sb.append(", ");
                sb.append(bookingAvailabilityService.formatSlot(slot));
                shown++;
            }
        }
        if (shown == 0) sb.append("none in the next 7 days — ask for another day");
        sb.append(bookingCalendarService.autoBookIfAvailable(tenant)
                ? ". If capacity is still available the system auto-books; if full/clash it goes to the team for an alternative. Do not say confirmed until the system confirms.\n"
                : ". A chosen slot is held for the team to confirm; do not say confirmed until the system confirms.\n");
        return sb.toString();
    }

    public String buildExtraInstructions(Tenant tenant, Lead lead, BookingRequest booking,
                                         List<Promotion> activePromos, boolean asksPromo) {
        return buildExtraInstructions(tenant, lead, booking, activePromos, asksPromo, tenant.getLocale());
    }

    public String buildExtraInstructions(Tenant tenant, Lead lead, BookingRequest booking,
                                         List<Promotion> activePromos, boolean asksPromo, String replyLocale) {
        String locale = localeCode(tenant, replyLocale);
        StringBuilder sb = new StringBuilder();
        sb.append("Coexistence: the customer stays on this clinic WhatsApp number. "
                + "Never ask them to message another number. Never invent prices or discounts.\n");
        sb.append("Published menu prices in CONTEXT (including lines like First Trial / from RM…) may be quoted. "
                + "If CONTEXT has a price, answer with it, for example First Trial from RM299 when that line is stored. "
                + "Do not say you cannot provide the exact price. Do not send the customer to another WhatsApp number when a price is in CONTEXT. "
                + "Ignore older notes that say no price was listed. Never invent a number that is not in CONTEXT. "
                + "When two uploads name a price for the same item, use the newest upload. "
                + "If an active promotion covers that item and states a price, use the promotional price. "
                + "Time-limited promotions/discounts are separate — only confirm those from the verified list below (if any).\n");
        sb.append("Known customer profile (only stated facts): ").append(profileLine(lead)).append("\n");
        if (lead != null && !blank(lead.getInterestTreatment())) {
            sb.append("Discussed treatment: ").append(lead.getInterestTreatment().trim()).append("\n");
            sb.append("If they ask the price for \"all\" or speak vaguely, they mean ")
                    .append(lead.getInterestTreatment().trim())
                    .append(" and related options just discussed — use CONTEXT prices for those.\n");
        }
        List<String> ask = missingProfileHints(lead);
        if (!ask.isEmpty() && !briefTone(tenant)) {
            sb.append("Ask at most 1–2 of these missing details if natural: ").append(join(ask)).append(".\n");
        }
        if (briefTone(tenant)) {
            sb.append("Reply in one or two short sentences. Answer only what the customer asked.\n");
        }
        if (asksPromo) {
            if (activePromos == null || activePromos.isEmpty()) {
                sb.append("No verified promotion is active today. Do not invent a promo or discount. "
                        + "Still quote published menu / trial prices from CONTEXT when present. "
                        + "Only if CONTEXT has no price at all, say you will check the latest promotion with the clinic.\n");
            } else {
                sb.append("Verified promotions active today (confirm only these; mention one only "
                        + "when the customer is asking about that offer/treatment):\n");
                appendPromos(sb, activePromos);
            }
        } else {
            sb.append("The customer did not ask about a promotion. Do not mention promotions, packages, or offers.\n");
        }
        if (booking != null && bookingAvailabilityService.preferenceTooSoon(
                booking.getPreferredDate(), booking.getPreferredTime(), Instant.now())) {
            sb.append("The customer's requested time is less than 2 hours from now (or already past). ")
                    .append("Bookings must be at least 2 hours ahead — do NOT accept or send that time to the team. ")
                    .append("Apologise briefly and offer later times only.\n");
            sb.append(calendarPromptLine(tenant, booking));
        } else if (booking != null && BookingRequest.COLLECTING.equals(booking.getStatus())) {
            List<IntakeSettingsService.Question> questions = intakeSettings.questions(tenant);
            Map<String, String> answers = answerValues(lead, questions);
            List<String> missingIds = questions.isEmpty()
                    ? missingBookingFields(booking)
                    : BookingAnswers.missing(questions, answers);
            List<String> missing = questionLabels(questions, missingIds);
            sb.append("Booking request in progress. ");
            if (missing.isEmpty()) {
                sb.append(bookingReceivedMessage(tenant, locale)).append("\n");
            } else {
                sb.append("Still need: ").append(join(missing)).append(". Ask for at most two of these now.\n");
                if (missingIds.contains("name") || missingIds.contains("phone")) {
                    sb.append("The request cannot be completed without the customer's name and a working phone number. "
                            + "Ask for those first. If a phone number they gave looks incomplete, ask them to send it again.\n");
                }
                sb.append(calendarPromptLine(tenant, booking));
            }
        } else if (booking != null && BookingRequest.CONFIRMED.equals(booking.getStatus())) {
            sb.append("The appointment is CONFIRMED for ")
                    .append(bookingAvailabilityService.formatSlot(booking.getSlotStart()))
                    .append(". Tell them clearly it is booked (e.g. \"Booked · ")
                    .append(bookingAvailabilityService.formatSlot(booking.getSlotStart()))
                    .append("\"). Do not ask them to wait for staff confirmation.\n");
        } else if (booking != null && BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus())) {
            sb.append("A booking request was sent to the receptionist. Remind them the appointment is not confirmed yet ")
                    .append("and staff will confirm in this same chat.\n");
            sb.append("The customer already requested a booking. Do not ask them to book, schedule, or arrange a consultation again.\n");
        } else if (booking != null && BookingRequest.REJECTED.equals(booking.getStatus())) {
            sb.append("The team rejected the last booking request because that time is not available. ")
                    .append("Do not say it is confirmed or still waiting. If they still want to come in, collect a new day and time.\n");
        } else if (leadQualifier.wantsBooking(lead.getPreferredSlot()) || lead.getStatus() != null
                && "BOOKING_REQUESTED".equals(lead.getStatus().name())) {
            sb.append("Customer wants an appointment. Collect this company's booking questions. ");
            sb.append(calendarPromptLine(tenant, booking));
        }
        if (booking != null && BookingRequest.CUSTOMER_EXISTING.equals(booking.getCustomerType())
                && "existing".equalsIgnoreCase(lead.getVisitType())) {
            sb.append("Our records show this is a returning customer. Do not ask whether it is their first visit.\n");
        }
        if (alreadyRequestedBooking(booking, lead)) {
            sb.append("The customer already requested a booking");
            if (lead != null && !blank(lead.getPreferredDay())) {
                sb.append(" for ").append(lead.getPreferredDay().trim());
                if (!blank(lead.getPreferredTime())) {
                    sb.append(" ").append(lead.getPreferredTime().trim());
                }
            }
            sb.append(". Answer only what they asked. Do not ask them to book, schedule, or arrange a consultation again.\n");
        }
        return sb.toString();
    }

    /** Drops a second request to book after this customer already asked for a slot. */
    public String withoutRepeatBookingAsk(String answer, BookingRequest booking, Lead lead) {
        if (answer == null) {
            return "";
        }
        if (!alreadyRequestedBooking(booking, lead)) {
            return answer;
        }
        String[] parts = answer.trim().split("(?<=[.!?])\\s+");
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i] == null ? "" : parts[i].trim();
            if (part.isEmpty() || asksToBookAgain(part)) {
                continue;
            }
            if (kept.length() > 0) {
                kept.append(' ');
            }
            kept.append(part);
        }
        return kept.length() == 0 ? answer.trim() : kept.toString();
    }

    private boolean alreadyRequestedBooking(BookingRequest booking, Lead lead) {
        if (booking != null && (BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus())
                || BookingRequest.CONFIRMED.equals(booking.getStatus()))) {
            return true;
        }
        return lead != null && !blank(lead.getPreferredDay()) && !blank(lead.getPreferredTime());
    }

    private static boolean asksToBookAgain(String sentence) {
        String text = sentence == null ? "" : sentence.toLowerCase();
        return text.contains("schedule a consultation")
                || text.contains("schedule a consult")
                || text.contains("book a consultation")
                || text.contains("book you in")
                || text.contains("help you book")
                || text.contains("would you like to schedule")
                || text.contains("shall we book")
                || text.contains("want to book");
    }

    private void appendPromos(StringBuilder sb, List<Promotion> promos) {
        for (Promotion p : promos) {
            sb.append("- ").append(p.getTitle());
            if (p.getDetails() != null && !p.getDetails().isEmpty()) {
                sb.append(": ").append(p.getDetails());
            }
            sb.append("\n");
        }
    }

    private boolean hasOpenBooking(Tenant tenant, String waUser) {
        return !openBookings(tenant, waUser).isEmpty();
    }

    static final java.util.List<String> OPEN_BOOKING_STATUSES = Arrays.asList(
            BookingRequest.COLLECTING, BookingRequest.SENT_TO_RECEPTIONIST);

    private List<BookingRequest> openBookings(Tenant tenant, String waUser) {
        if (tenant == null || tenant.getId() == null || waUser == null) {
            return new ArrayList<BookingRequest>();
        }
        return bookingRequestRepository.findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc(
                tenant.getId(), waUser, OPEN_BOOKING_STATUSES);
    }

    static String normalizeTreatment(String treatment) {
        return treatment == null ? "" : treatment.trim().toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\s+", " ");
    }

    private static boolean sameText(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        return x.equals(y);
    }

    /** Open request for this lead + treatment; a blank-treatment row matches any. */
    BookingRequest findOpenBooking(Tenant tenant, String waUser, String treatmentHint) {
        List<BookingRequest> open = openBookings(tenant, waUser);
        String want = normalizeTreatment(treatmentHint);
        BookingRequest blankMatch = null;
        for (BookingRequest row : open) {
            String have = normalizeTreatment(row.getTreatment());
            if (want.isEmpty() || want.equals(have)) {
                return row;
            }
            if (have.isEmpty() && blankMatch == null) {
                blankMatch = row;
            }
        }
        return blankMatch;
    }

    /**
     * Merge duplicate pending rows (same lead + treatment) into one kept row.
     * Keeper = most data, then SENT over COLLECTING, then earliest. Other rows
     * become SUPERSEDED with audit fields; no customer notification is sent.
     * Idempotent: safe on every dashboard/CRM load. Returns rows superseded.
     */
    @Transactional
    public int dedupeOpenBookings(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return 0;
        }
        List<BookingRequest> open = bookingRequestRepository
                .findByTenantIdAndStatusInOrderByCreatedAtAsc(tenant.getId(), OPEN_BOOKING_STATUSES);
        Map<String, List<BookingRequest>> groups =
                new java.util.LinkedHashMap<String, List<BookingRequest>>();
        for (BookingRequest row : open) {
            String key = String.valueOf(row.getWaUser()) + "\u0001"
                    + normalizeTreatment(row.getTreatment());
            List<BookingRequest> group = groups.get(key);
            if (group == null) {
                group = new ArrayList<BookingRequest>();
                groups.put(key, group);
            }
            group.add(row);
        }
        // Blank-treatment rows for a lead with exactly one named group belong to it.
        List<String> keys = new ArrayList<String>(groups.keySet());
        for (String key : keys) {
            if (!key.endsWith("\u0001")) {
                continue;
            }
            String wa = key.substring(0, key.length() - 1);
            String named = null;
            for (String other : keys) {
                if (other.startsWith(wa) && !other.equals(key)) {
                    if (named != null) {
                        named = null;
                        break;
                    }
                    named = other;
                }
            }
            if (named != null) {
                groups.get(named).addAll(groups.remove(key));
            }
        }
        int superseded = 0;
        for (List<BookingRequest> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            BookingRequest keeper = group.get(0);
            for (BookingRequest row : group) {
                if (bookingDataScore(row) > bookingDataScore(keeper)
                        || (bookingDataScore(row) == bookingDataScore(keeper)
                                && BookingRequest.SENT_TO_RECEPTIONIST.equals(row.getStatus())
                                && !BookingRequest.SENT_TO_RECEPTIONIST.equals(keeper.getStatus()))) {
                    keeper = row;
                }
            }
            for (BookingRequest row : group) {
                if (row == keeper) {
                    continue;
                }
                mergeBookingInto(keeper, row);
                row.setStatus(BookingRequest.SUPERSEDED);
                row.setSlotStart(null);
                row.setSupersededAt(Instant.now());
                row.setSupersededById(keeper.getId());
                bookingRequestRepository.save(row);
                superseded++;
            }
            bookingRequestRepository.save(keeper);
        }
        if (superseded > 0) {
            log.info("Merged {} duplicate pending booking requests tenant={}",
                    superseded, tenant.getCode());
        }
        return superseded;
    }

    private static int bookingDataScore(BookingRequest b) {
        int score = 0;
        if (!blankStatic(b.getName())) score++;
        if (!blankStatic(b.getPhone())) score++;
        if (!blankStatic(b.getTreatment())) score++;
        if (!blankStatic(b.getPreferredDate())) score++;
        if (!blankStatic(b.getPreferredTime())) score++;
        if (!blankStatic(b.getVisitType())) score++;
        if (!blankStatic(b.getAnswers())) score++;
        if (b.getLeadId() != null) score++;
        if (b.getSlotStart() != null) score++;
        return score;
    }

    private static boolean blankStatic(String v) {
        return v == null || v.trim().isEmpty();
    }

    private static void mergeBookingInto(BookingRequest keeper, BookingRequest dup) {
        if (blankStatic(keeper.getName()) && !blankStatic(dup.getName())) keeper.setName(dup.getName());
        if (blankStatic(keeper.getPhone()) && !blankStatic(dup.getPhone())) keeper.setPhone(dup.getPhone());
        if (blankStatic(keeper.getIc()) && !blankStatic(dup.getIc())) keeper.setIc(dup.getIc());
        if (blankStatic(keeper.getTreatment()) && !blankStatic(dup.getTreatment())) {
            keeper.setTreatment(dup.getTreatment());
        }
        // Latest stated preference wins when the duplicate is newer than the keeper.
        boolean dupNewer = dup.getCreatedAt() != null && keeper.getCreatedAt() != null
                && dup.getCreatedAt().isAfter(keeper.getCreatedAt());
        if (!blankStatic(dup.getPreferredDate())
                && (blankStatic(keeper.getPreferredDate()) || dupNewer)) {
            keeper.setPreferredDate(dup.getPreferredDate());
        }
        if (!blankStatic(dup.getPreferredTime())
                && (blankStatic(keeper.getPreferredTime()) || dupNewer)) {
            keeper.setPreferredTime(dup.getPreferredTime());
        }
        if (blankStatic(keeper.getVisitType()) && !blankStatic(dup.getVisitType())) {
            keeper.setVisitType(dup.getVisitType());
        }
        if (blankStatic(keeper.getAnswers()) && !blankStatic(dup.getAnswers())) {
            keeper.setAnswers(dup.getAnswers());
        }
        if (keeper.getLeadId() == null) keeper.setLeadId(dup.getLeadId());
        if (BookingRequest.SENT_TO_RECEPTIONIST.equals(dup.getStatus())) {
            keeper.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        }
        if (keeper.getSentAt() == null || (dup.getSentAt() != null
                && dup.getSentAt().isBefore(keeper.getSentAt()))) {
            keeper.setSentAt(dup.getSentAt());
        }
    }

    private void applyExtracted(BookingRequest booking, Map<String, String> extracted) {
        if (extracted == null) {
            return;
        }
        if (!blank(extracted.get("name"))) booking.setName(extracted.get("name"));
        if (!blank(extracted.get("ic"))) booking.setIc(IntakeSettingsService.clipIc(extracted.get("ic")));
        if (!blank(extracted.get("treatment"))) booking.setTreatment(extracted.get("treatment"));
        if (!blank(extracted.get("preferredDay"))) booking.setPreferredDate(extracted.get("preferredDay"));
        if (!blank(extracted.get("preferredDate"))) booking.setPreferredDate(extracted.get("preferredDate"));
        if (!blank(extracted.get("preferredTime"))) booking.setPreferredTime(extracted.get("preferredTime"));
        if (!blank(extracted.get("visitType"))) booking.setVisitType(extracted.get("visitType"));
    }

    private Map<String, String> answerValues(Lead lead, List<IntakeSettingsService.Question> questions) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        if (questions == null) {
            return values;
        }
        for (int i = 0; i < questions.size(); i++) {
            IntakeSettingsService.Question question = questions.get(i);
            if (question == null || question.field == null) {
                continue;
            }
            String value = intakeSettings.value(lead, question.field);
            if (!blank(value)) {
                values.put(question.field, value.trim());
            }
        }
        return values;
    }

    /** Day, time, and phone stay in columns because the slot calendar reads them. */
    private void applyKnownColumns(BookingRequest booking, Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        if (validName(values.get("name"))) {
            booking.setName(values.get("name").trim());
        }
        String phone = PhoneNumbers.canonical(values.get("phone"));
        if (phone != null) {
            booking.setPhone(phone);
        }
        if (!blank(values.get("ic"))) {
            booking.setIc(IntakeSettingsService.clipIc(values.get("ic")));
        }
        if (!blank(values.get("treatment"))) {
            booking.setTreatment(values.get("treatment").trim());
        }
        if (!blank(values.get("preferredDay"))) {
            booking.setPreferredDate(values.get("preferredDay").trim());
        } else if (!blank(values.get("preferredDate"))) {
            booking.setPreferredDate(values.get("preferredDate").trim());
        }
        if (!blank(values.get("preferredTime"))) {
            booking.setPreferredTime(values.get("preferredTime").trim());
        }
        if (!blank(values.get("visitType"))) {
            booking.setVisitType(values.get("visitType").trim());
        }
    }

    private boolean bookingReady(List<IntakeSettingsService.Question> questions,
                                 Map<String, String> values, BookingRequest booking) {
        if (questions == null || questions.isEmpty()) {
            return missingBookingFields(booking).isEmpty();
        }
        return BookingAnswers.missing(questions, values).isEmpty();
    }

    private static List<String> questionLabels(List<IntakeSettingsService.Question> questions, List<String> fieldIds) {
        List<String> labels = new ArrayList<String>();
        if (fieldIds == null) {
            return labels;
        }
        for (int i = 0; i < fieldIds.size(); i++) {
            String field = fieldIds.get(i);
            String label = field;
            if (questions != null) {
                for (int q = 0; q < questions.size(); q++) {
                    IntakeSettingsService.Question question = questions.get(q);
                    if (question != null && field.equals(question.field) && !blank(question.label)) {
                        label = question.label;
                        break;
                    }
                }
            }
            labels.add(label);
        }
        return labels;
    }

    private static String answerLines(BookingRequest booking) {
        String lines = BookingAnswers.lines(booking == null ? null : booking.getAnswers());
        if (!lines.isEmpty()) {
            return lines;
        }
        return "Treatment: " + safe(booking == null ? null : booking.getTreatment()) + "\n"
                + "Date: " + safe(booking == null ? null : booking.getPreferredDate()) + "\n"
                + "Time: " + safe(booking == null ? null : booking.getPreferredTime()) + "\n"
                + "Visit: " + safe(booking == null ? null : booking.getVisitType());
    }

    private void mergeProfile(Lead lead, Map<String, String> extracted) {
        if (extracted == null || extracted.isEmpty()) {
            return;
        }
        // Name / phone / occupation / concern: reject free-text interest lines the extractor mis-labels.
        if (LeadFieldGuard.validPersonName(extracted.get("name"))) {
            lead.setName(extracted.get("name").trim());
        }
        if (LeadFieldGuard.validContactPhone(extracted.get("phone"))) {
            String stated = PhoneNumbers.canonical(extracted.get("phone"));
            if (stated != null) {
                lead.setPhone(stated);
            }
        }
        if (extracted.get("age") != null) lead.setAge(extracted.get("age"));
        if (extracted.get("gender") != null) lead.setGender(extracted.get("gender"));
        if (extracted.get("location") != null) lead.setLocation(extracted.get("location"));
        if (LeadFieldGuard.validOccupation(extracted.get("occupation"))) {
            lead.setOccupation(extracted.get("occupation").trim());
        }
        if (LeadFieldGuard.validMainConcern(extracted.get("mainConcern"))) {
            lead.setMainConcern(extracted.get("mainConcern").trim());
        }
        if (extracted.get("budget") != null) lead.setBudget(extracted.get("budget"));
        if (extracted.get("preferredDay") != null) lead.setPreferredDay(extracted.get("preferredDay"));
        if (extracted.get("preferredTime") != null) lead.setPreferredTime(extracted.get("preferredTime"));
        if (extracted.get("referralSource") != null) lead.setReferralSource(extracted.get("referralSource"));
        if (extracted.get("visitType") != null) lead.setVisitType(extracted.get("visitType"));
        if (extracted.get("previousTreatments") != null) lead.setPreviousTreatments(extracted.get("previousTreatments"));
        if (extracted.get("treatment") != null) lead.setInterestTreatment(extracted.get("treatment"));
        sanitizeCapturedFields(lead);
    }

    /**
     * WhatsApp {@code contacts[].profile.name} when Meta sends it. Contact stays the WA number
     * unless the customer already gave another valid phone.
     */
    @Transactional
    public Lead applyWhatsAppProfile(Lead lead, String profileName) {
        if (lead == null) {
            return null;
        }
        sanitizeCapturedFields(lead);
        if (LeadFieldGuard.validPersonName(profileName)) {
            String current = lead.getName();
            if (blank(current) || !LeadFieldGuard.validPersonName(current)
                    || (lead.getWaUser() != null && current.trim().equals(lead.getWaUser().trim()))) {
                lead.setName(profileName.trim());
            }
        }
        return leadRepository.save(lead);
    }

    /** Drop polluted chips and keep contact as the WhatsApp number when no other valid phone exists. */
    static void sanitizeCapturedFields(Lead lead) {
        if (lead == null) {
            return;
        }
        if (!blank(lead.getName()) && !LeadFieldGuard.validPersonName(lead.getName())) {
            lead.setName(null);
        }
        if (!blank(lead.getOccupation()) && !LeadFieldGuard.validOccupation(lead.getOccupation())) {
            lead.setOccupation(null);
        }
        if (!blank(lead.getMainConcern()) && !LeadFieldGuard.validMainConcern(lead.getMainConcern())) {
            lead.setMainConcern(null);
        }
        String phone = lead.getPhone();
        if (!LeadFieldGuard.validContactPhone(phone)) {
            if (!facebook(lead) && !blank(lead.getWaUser()) && PhoneNumbers.valid(lead.getWaUser())) {
                lead.setPhone(PhoneNumbers.canonical(lead.getWaUser()));
            } else if (!PhoneNumbers.valid(phone)) {
                lead.setPhone(null);
            }
        }
    }

    /** Persist cleaned captured fields so Conversation stops showing interest text as contact/occupation. */
    @Transactional
    public Lead sanitizeAndSaveLead(Lead lead) {
        if (lead == null) {
            return null;
        }
        sanitizeCapturedFields(lead);
        return leadRepository.save(lead);
    }

    private static String mergeTags(String existingCsv, Set<String> add) {
        Set<String> all = new LinkedHashSet<String>();
        if (existingCsv != null && !existingCsv.trim().isEmpty()) {
            for (String part : existingCsv.split(",")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    all.add(t);
                }
            }
        }
        if (add != null) {
            all.addAll(add);
        }
        if (all.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (String t : all) {
            if (sb.length() > 0) {
                sb.append(",");
            }
            sb.append(t);
        }
        return sb.toString();
    }

    private static LeadType stronger(LeadType current, LeadType next) {
        if (current == null) {
            return next;
        }
        if (next == null) {
            return current;
        }
        return next.ordinal() >= current.ordinal() ? next : current;
    }

    private static String profileLine(Lead lead) {
        StringBuilder sb = new StringBuilder();
        appendPair(sb, "name", lead.getName());
        // IC is never sent to the LLM (PDPA): profile facts for the model exclude national IDs.
        appendPair(sb, "age", lead.getAge());
        appendPair(sb, "gender", lead.getGender());
        appendPair(sb, "location", lead.getLocation());
        appendPair(sb, "occupation", lead.getOccupation());
        appendPair(sb, "concern", lead.getMainConcern());
        appendPair(sb, "budget", lead.getBudget());
        appendPair(sb, "day", lead.getPreferredDay());
        appendPair(sb, "time", lead.getPreferredTime());
        appendPair(sb, "referral", lead.getReferralSource());
        appendPair(sb, "visit", lead.getVisitType());
        appendPair(sb, "previous", lead.getPreviousTreatments());
        appendPair(sb, "interest", lead.getInterestTreatment());
        return sb.length() == 0 ? "(none yet)" : sb.toString();
    }

    private static List<String> missingProfileHints(Lead lead) {
        List<String> missing = new ArrayList<String>();
        if (blank(lead.getName())) missing.add("name");
        if (blank(lead.getVisitType())) missing.add("first or existing visit");
        if (blank(lead.getMainConcern()) && blank(lead.getInterestTreatment())) {
            missing.add("main concern or treatment interest");
        }
        if (blank(lead.getPreferredDay())) missing.add("preferred day");
        if (blank(lead.getPreferredTime())) missing.add("preferred time");
        if (missing.size() > 2) {
            return missing.subList(0, 2);
        }
        return missing;
    }

    private static void appendPair(StringBuilder sb, String key, String value) {
        if (!blank(value)) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(key).append("=").append(value);
        }
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static String localeCode(Tenant tenant, String locale) {
        if (locale != null && !locale.trim().isEmpty()) {
            return locale;
        }
        return tenant == null ? "en" : tenant.getLocale();
    }

    private boolean briefTone(Tenant tenant) {
        if (tenant == null) {
            return false;
        }
        String persona = tenant.getPersonaPrompt();
        if (persona != null && persona.toLowerCase().contains("short and simple")) {
            return true;
        }
        if (tenant.getId() == null) {
            return false;
        }
        List<ChatbotAgent> agents = chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId());
        for (int i = 0; i < agents.size(); i++) {
            ChatbotAgent agent = agents.get(i);
            if (agent != null && ChatbotAgentService.briefTone(agent.getPersonality())) {
                return true;
            }
        }
        return false;
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String safe(String s) {
        return blank(s) ? "-" : s.trim();
    }
}
