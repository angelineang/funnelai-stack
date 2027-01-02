package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.service.RagService.AskResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * One customer message on WhatsApp or Facebook Messenger.
 * Personality, language, model, knowledge, cache, handover, and the company's chat timeout are shared.
 */
@Service
public class CustomerMessageService {

    private static final Logger log = LoggerFactory.getLogger(CustomerMessageService.class);

    /**
     * Written while staff owns the chat so Conversation can show the customer line without
     * forever-loading typing dots. Cleared / answered when staff hands back to the bot.
     */
    public static final String HELD_ANSWER = "[held]";

    public interface ReplySender {
        /** Returns provider message id, "mock" when mock Meta swallowed it, or null. */
        String send(String text);
    }

    private final SubscriptionBillingService subscriptionBillingService;
    private final LeadConversionService leadConversionService;
    private final ConversationService conversationService;
    private final RagService ragService;
    private final LocaleService localeService;
    private final IntakeSettingsService intakeSettings;
    private final SemanticHandoverService semanticHandover;
    private final SemanticGreetingService semanticGreeting;
    private final LoyaltyService loyaltyService;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final CustomerMemoryService customerMemoryService;
    private final AgentActionService agentActionService;
    private final AppProperties appProperties;
    private DeterministicReplyService deterministicReplyService;
    private CatalogService catalogService;
    private TenantMemoryService tenantMemoryService;
    private AutomationFlowService automationFlowService;
    private CustomerPaymentService customerPayments;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPayments(CustomerPaymentService customerPayments) {
        this.customerPayments = customerPayments;
    }

    private String withDeposit(Tenant tenant, BookingRequest booking, String message) {
        if (customerPayments == null || booking == null
                || !BookingRequest.CONFIRMED.equals(booking.getStatus())) return message;
        try {
            String deposit = customerPayments.onBookingConfirmed(tenant, booking);
            return deposit == null || deposit.trim().isEmpty() ? message : message + "\n\n" + deposit;
        } catch (RuntimeException e) {
            log.warn("Deposit on auto-confirm failed booking {}: {}", booking.getId(), e.getMessage());
            return message;
        }
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAutomationFlowService(AutomationFlowService automationFlowService) {
        this.automationFlowService = automationFlowService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantMemoryService(TenantMemoryService tenantMemoryService) {
        this.tenantMemoryService = tenantMemoryService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeterministicReplyService(DeterministicReplyService deterministicReplyService) {
        this.deterministicReplyService = deterministicReplyService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCatalogService(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    public CustomerMessageService(SubscriptionBillingService subscriptionBillingService,
                                  LeadConversionService leadConversionService,
                                  ConversationService conversationService,
                                  RagService ragService,
                                  LocaleService localeService,
                                  IntakeSettingsService intakeSettings,
                                  SemanticHandoverService semanticHandover,
                                  SemanticGreetingService semanticGreeting,
                                  LoyaltyService loyaltyService,
                                  KnowledgeChunkRepository knowledgeChunkRepository,
                                  CustomerMemoryService customerMemoryService,
                                  AgentActionService agentActionService,
                                  AppProperties appProperties) {
        this.subscriptionBillingService = subscriptionBillingService;
        this.leadConversionService = leadConversionService;
        this.conversationService = conversationService;
        this.ragService = ragService;
        this.localeService = localeService;
        this.intakeSettings = intakeSettings;
        this.semanticHandover = semanticHandover;
        this.semanticGreeting = semanticGreeting;
        this.loyaltyService = loyaltyService;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.customerMemoryService = customerMemoryService;
        this.agentActionService = agentActionService;
        this.appProperties = appProperties;
    }

    /** Send and record delivery outcome on the turn row; rethrows so callers keep their handling. */
    private String deliver(ChatLog turn, ReplySender sender, String text) {
        try {
            String sentId = sender.send(text);
            conversationService.markDelivery(turn, "mock".equals(sentId) ? "mock" : "sent",
                    "mock".equals(sentId)
                            ? "Mock Meta is enabled on the server (APP_MOCK_META=true); message was not delivered."
                            : null, sentId);
            return sentId;
        } catch (RuntimeException e) {
            conversationService.markDelivery(turn, "failed", e.getMessage());
            throw e;
        }
    }

    /** Sender identity is mandatory: a blank id orphans the chat (wa_user null). */
    public static String requireUserId(String userId) {
        if (userId == null || userId.trim().isEmpty()) {
            throw new IllegalArgumentException("Sender identity is required");
        }
        return userId.trim();
    }

    /**
     * Stores the inbound text on this company's conversation and does not send a reply.
     * Used when Facebook delivered a message but this company has no page token.
     */
    public void storeWithoutReply(Tenant tenant, String userId, String text, String channel) {
        if (MetaSystemEvent.isSystemText(text)) {
            storeSystemEvent(tenant, userId, text, channel, null);
            return;
        }
        userId = requireUserId(userId);
        Lead lead = leadConversionService.touchLead(tenant, userId, text);
        markChannel(lead, userId, channel);
        String emotion = ragService.emotionOf(tenant, text);
        LeadQualifier qualifier = leadConversionService.qualifier();
        if (lead.getIntakePending() != null) {
            if (semanticGreeting.isGreeting(text)
                    || (qualifier.isInterested(text) && !qualifier.wantsBooking(text))) {
                lead = intakeSettings.clearPending(lead);
            } else {
                intakeSettings.storePendingAnswer(lead, text);
            }
            markChannel(lead, userId, channel);
        }
        conversationService.enrichLead(tenant, lead, text, emotion);
        ragService.logOnly(tenant, userId, text, "", emotion);
    }

    /**
     * Meta system/call event (missed call, call prompt): record it in the
     * thread as a system line and notify the team about a missed call.
     * Never a bot reply, never profile/intake extraction.
     */
    public void storeSystemEvent(Tenant tenant, String userId, String text, String channel,
                                 String externalMessageId) {
        userId = requireUserId(userId);
        Lead lead = leadConversionService.touchLead(tenant, userId, "");
        markChannel(lead, userId, channel);
        conversationService.storeSystemEvent(tenant, userId, text, externalMessageId);
        if (MetaSystemEvent.isMissedCall(text)) {
            String who = lead.getName() != null && !lead.getName().trim().isEmpty()
                    ? lead.getName().trim() : userId;
            conversationService.notifyStaff(tenant, "Missed call from " + who + " on Messenger.");
        }
    }

    /**
     * A WhatsApp voice note arrived with no transcript. Stores that fact and asks the customer
     * to type it. Does not search the knowledge base.
     */
    public void replyUnheardVoice(Tenant tenant, String userId, ReplySender sender, String channel,
                                  String whatsAppProfileName) {
        String reply = localeService.msg("bot.voice.unheard", tenant.getLocale());
        if (reply == null || reply.trim().isEmpty() || "bot.voice.unheard".equals(reply)) {
            reply = "I couldn't hear that voice message. Please type it or send it again.";
        }
        replyWith(tenant, userId, "(voice message)", reply, sender, channel, whatsAppProfileName);
    }

    /** Stores the customer line and sends this exact reply. No knowledge search. */
    public void replyWith(Tenant tenant, String userId, String question, String answer, ReplySender sender,
                          String channel, String whatsAppProfileName) {
        userId = requireUserId(userId);
        if (!subscriptionBillingService.canUseBot(tenant)) {
            String msg = localeService.msg("billing.past_due", tenant.getLocale());
            sender.send(msg);
            throw new IllegalStateException("Subscription inactive for tenant " + tenant.getCode());
        }
        Lead lead = leadConversionService.touchLead(tenant, userId, question);
        markChannel(lead, userId, channel);
        lead = conversationService.applyWhatsAppProfile(lead, whatsAppProfileName);
        String emotion = ragService.emotionOf(tenant, question);
        lead = conversationService.enrichLead(tenant, lead, question, emotion);
        ChatLog turn = ragService.openTurn(tenant, userId, question, emotion);
        ragService.closeTurnMeta(turn, answer, emotion, false, 0, ReplyIntent.classify(question), true, "deterministic");
        try {
            deliver(turn, sender, answer);
        } catch (RuntimeException e) {
            log.warn("Fixed reply send failed for {}: {}", userId, e.getMessage());
        }
    }

    public AskResult handle(Tenant tenant, String userId, String text, ReplySender sender, String channel) {
        return handle(tenant, userId, text, sender, channel, null);
    }

    public AskResult handle(Tenant tenant, String userId, String text, ReplySender sender, String channel,
                            String whatsAppProfileName) {
        return handle(tenant, userId, text, sender, channel, whatsAppProfileName, null);
    }

    public AskResult handle(Tenant tenant, String userId, String text, ReplySender sender, String channel,
                            String whatsAppProfileName, String externalMessageId) {
        if (MetaSystemEvent.isSystemText(text)) {
            storeSystemEvent(tenant, userId, text, channel, externalMessageId);
            return AskResult.fromLead("", "neutral", false, 0, false, null);
        }
        userId = requireUserId(userId);
        String replyLocale = localeService.replyLocale(text, tenant.getLocale());

        if (!subscriptionBillingService.canUseBot(tenant)) {
            String msg = localeService.msg("billing.past_due", tenant.getLocale());
            sender.send(msg);
            throw new IllegalStateException("Subscription inactive for tenant " + tenant.getCode());
        }

        boolean alreadyHandover = leadConversionService.isHandover(tenant.getId(), userId);
        Lead lead = leadConversionService.touchLead(tenant, userId, text);
        markChannel(lead, userId, channel);
        lead = conversationService.applyWhatsAppProfile(lead, whatsAppProfileName);
        String emotion = ragService.emotionOf(tenant, text);
        LeadQualifier qualifier = leadConversionService.qualifier();
        boolean greeting = semanticGreeting.isGreeting(text);
        // Pure greetings / treatment interest are not answers to open intake slots.
        String pendingField = lead.getIntakePending();
        boolean invalidIntakeAnswer = false;
        if (pendingField != null) {
            if (greeting || (qualifier.isInterested(text) && !qualifier.wantsBooking(text))) {
                lead = intakeSettings.clearPending(lead);
            } else if (!intakeSettings.storePendingAnswer(lead, text)) {
                invalidIntakeAnswer = true;
            }
            markChannel(lead, userId, channel);
        }
        lead = conversationService.enrichLead(tenant, lead, text, emotion);

        // Commit the customer question first so Conversation UI can show it while the bot thinks.
        ChatLog turn = ragService.openTurn(tenant, userId, text, emotion);
        // Provider mid on the row: conversation sync dedupes against this,
        // and a webhook retry can see the message is already stored.
        conversationService.markExternalId(turn, externalMessageId);

        if (invalidIntakeAnswer) {
            String retry = invalidIntakeLine(tenant, pendingField, replyLocale);
            ragService.closeTurnMeta(turn, retry, emotion, false, 0, ReplyIntent.classify(text), true, "clarify");
            try {
                deliver(turn, sender, retry);
            } catch (RuntimeException e) {
                log.warn("Intake re-prompt send failed for {}: {}", userId, e.getMessage());
            }
            return AskResult.fromLead(retry, emotion, false, 0, false, lead);
        }

        if (alreadyHandover) {
            // Customer silent for the company chat timeout → human session ends; this message goes to the bot.
            if (conversationService.endIdleHandover(tenant, lead, Instant.now())) {
                alreadyHandover = false;
            } else {
                conversationService.notifyStaff(tenant,
                        "New message while handover (" + safe(lead.getHandoverReason()) + ") from "
                                + userId + ": " + trimAlert(text));
                // Must close the open turn — empty answer left the Conversation typing dots forever after handback.
                ragService.closeTurnMeta(turn, HELD_ANSWER, emotion, false, 0, ReplyIntent.HANDOVER, true, "handover");
                return AskResult.paused("", emotion, lead);
            }
        }

        return continueBotReply(tenant, userId, text, sender, channel, replyLocale, lead, emotion, greeting,
                qualifier, turn);
    }

    /**
     * After staff clears handover, answer the latest customer line that was only held for humans.
     * Reuses that chat row so the UI does not keep an empty pending turn.
     */
    public AskResult answerHeldAfterHandback(Tenant tenant, String userId, ReplySender sender, String channel) {
        ChatLog held = conversationService.findHeldCustomerTurn(tenant, userId);
        if (held == null || held.getQuestion() == null || held.getQuestion().trim().isEmpty()) {
            return null;
        }
        String text = held.getQuestion().trim();
        String replyLocale = localeService.replyLocale(text, tenant.getLocale());
        Lead lead = leadConversionService.touchLead(tenant, userId, text);
        markChannel(lead, userId, channel);
        conversationService.sanitizeAndSaveLead(lead);
        String emotion = ragService.emotionOf(tenant, text);
        LeadQualifier qualifier = leadConversionService.qualifier();
        boolean greeting = semanticGreeting.isGreeting(text);
        try {
            lead = conversationService.enrichLead(tenant, lead, text, emotion);
            return continueBotReply(tenant, userId, text, sender, channel, replyLocale, lead, emotion, greeting,
                    qualifier, held);
        } catch (RuntimeException ex) {
            log.warn("Handback resume failed for {}: {}", userId, ex.getMessage());
            // Keep a warm hello for greetings — never replace with cold bot.fallback knowledge copy.
            String rescue = greeting
                    ? localeService.greetingReply(text, replyLocale)
                    : localeService.msg("bot.fallback", replyLocale);
            if (rescue == null || rescue.trim().isEmpty()
                    || "bot.fallback".equals(rescue) || rescue.startsWith("bot.greeting")) {
                rescue = greeting
                        ? "Hi! So glad you reached out — how can I help you today?"
                        : "I'm not sure about that yet. Would you like me to connect you with our team?";
            }
            // If greet/ask already wrote a real answer, keep it in the UI instead of overwriting.
            String existing = held.getAnswer();
            boolean keepExisting = existing != null && !existing.trim().isEmpty()
                    && !HELD_ANSWER.equals(existing.trim());
            String shown = keepExisting ? existing.trim() : rescue;
            if (!keepExisting) {
                ragService.closeTurnMeta(held, shown, emotion, false, 0, ReplyIntent.classify(text), true, greeting ? "greeting" : "deterministic");
            }
            try {
                deliver(held, sender, shown);
            } catch (RuntimeException sendEx) {
                log.warn("Handback rescue send failed for {}: {}", userId, sendEx.getMessage());
            }
            return AskResult.fromLead(shown, emotion, false, 0, !greeting, lead);
        }
    }

    private AskResult continueBotReply(Tenant tenant, String userId, String text, ReplySender sender,
                                       String channel, String replyLocale, Lead lead, String emotion,
                                       boolean greeting, LeadQualifier qualifier, ChatLog turn) {
        // A YES/NO to a proposed booking executes/cancels that guarded action first.
        AgentActionService.Outcome action = agentActionService.handleConfirmation(tenant, lead, text, replyLocale);
        if (action != null && action.reply != null) {
            ragService.closeTurnMeta(turn, action.reply, emotion, false, 0, ReplyIntent.BOOKING, true, "deterministic");
            try {
                deliver(turn, sender, action.reply);
            } catch (RuntimeException e) {
                log.warn("Agent action reply failed for {}: {}", userId, e.getMessage());
            }
            customerMemoryService.remember(tenant, lead, replyLocale, null);
            return AskResult.fromLead(action.reply, emotion, false, 0, false, lead);
        }
        // Chat keyword flows (Automation tab): an enabled flow whose keyword
        // matches runs its steps instead of the normal bot reply. Already-
        // handover chats never reach here (held above), so flows cannot loop
        // while staff owns the chat. No match / duplicate → normal path.
        if (automationFlowService != null) {
            AutomationFlowService.Outcome flow = automationFlowService.tryRun(
                    tenant, lead, userId, text, channel, replyLocale,
                    turn == null ? null : turn.getExternalId());
            // Silent flow (tag / create-lead only): side effects ran, then the
            // normal bot reply continues below.
            if (flow != null && (flow.handover || (flow.reply != null && !flow.reply.trim().isEmpty()))) {
                String reply = flow.reply == null ? "" : flow.reply;
                ragService.closeTurnMeta(turn, reply, emotion, false, 0,
                        flow.handover ? ReplyIntent.HANDOVER : ReplyIntent.classify(text), true, "deterministic");
                if (!reply.isEmpty()) {
                    try {
                        deliver(turn, sender, reply);
                    } catch (RuntimeException e) {
                        log.warn("Flow reply failed for {}: {}", userId, e.getMessage());
                    }
                }
                if (flow.handover) {
                    return AskResult.paused(reply, emotion, lead);
                }
                customerMemoryService.remember(tenant, lead, replyLocale, null);
                return AskResult.fromLead(reply, emotion, false, 0, false, lead);
            }
        }
        // Keyword rules win. When none match, the cheap model may still ask for a person.
        String handoverReason = intakeSettings.detect(tenant, text, emotion);
        if (handoverReason == null && semanticHandover != null) {
            handoverReason = semanticHandover.detect(text, emotion);
        }
        if (handoverReason != null) {
            lead = conversationService.markHandover(tenant, lead, handoverReason);
            String customerMsg = conversationService.customerHandoverMessage(tenant, handoverReason, replyLocale);
            ragService.closeTurnMeta(turn, customerMsg, emotion, false, 0, ReplyIntent.HANDOVER, true, "handover");
            try {
                deliver(turn, sender, customerMsg);
            } catch (RuntimeException e) {
                log.warn("Handover customer message failed for {}: {}", userId, e.getMessage());
            }
            conversationService.notifyStaff(tenant,
                    "Handover (" + handoverReason + ") for " + userId + " on " + tenant.getCode()
                            + ". Continue this chat from FunnelAI on " + handoverWhere(channel) + ". Message: "
                            + trimAlert(text));
            return AskResult.paused(customerMsg, emotion, lead);
        }

        if (LoyaltyService.wantsRedeem(text)) {
            String reply;
            try {
                reply = loyaltyService.customerRedeem(tenant, lead, replyLocale);
            } catch (RuntimeException ex) {
                reply = ex.getMessage() == null ? "The card is not full yet." : ex.getMessage();
            }
            ragService.closeTurnMeta(turn, reply, emotion, false, 0, ReplyIntent.STAMP, true, "deterministic");
            try {
                deliver(turn, sender, reply);
            } catch (RuntimeException e) {
                log.warn("Redeem reply failed for {}: {}", userId, e.getMessage());
            }
            return AskResult.fromLead(reply, emotion, false, 0, false, lead);
        }

        // Zero-token deterministic answers (stamp balance / booking status / hours / location)
        // when intent is clear and stored data exists; otherwise fall through to RAG.
        if (deterministicReplyService != null && !greeting) {
            DeterministicReplyService.Reply deterministic =
                    deterministicReplyService.reply(tenant, lead, userId, text, replyLocale);
            if (deterministic != null) {
                ragService.closeTurnMeta(turn, deterministic.text, emotion, false, 0,
                        deterministic.intent, true, "deterministic");
                try {
                    deliver(turn, sender, deterministic.text);
                } catch (RuntimeException e) {
                    log.warn("Deterministic reply failed for {}: {}", userId, e.getMessage());
                }
                customerMemoryService.remember(tenant, lead, replyLocale, null);
                return AskResult.fromLead(deterministic.text, emotion, false, 0, false, lead)
                        .withMeta(deterministic.intent, true, "deterministic");
            }
        }

        // Pure greetings skip intake + knowledge and use a deterministic warm hello (no LLM).
        if (greeting) {
            AskResult greet = ragService.greet(tenant, userId, text, turn);
            String hello = greet.getAnswer();
            String status = loyaltyService.statusForCustomer(tenant, lead);
            if (status != null && !status.isEmpty()) {
                hello = hello + "\n\n" + status;
            }
            // P1d: once the owner chose a business type, the greeting
            // carries that type's menu (book / shop / talk to team).
            // Unset tenants keep the previous greeting untouched.
            if (catalogService != null && CatalogService.typeOf(tenant) != null) {
                hello = hello + "\n\n" + catalogService.menuText(tenant, replyLocale);
            }
            if ((status != null && !status.isEmpty())
                    || (catalogService != null && CatalogService.typeOf(tenant) != null)) {
                ragService.closeTurnMeta(turn, hello, greet.getEmotion(), false, 0, ReplyIntent.GREETING, true, "greeting");
            }
            try {
                deliver(turn, sender, hello);
            } catch (RuntimeException e) {
                // Keep the warm hello in Conversation even when WhatsApp Graph send fails.
                log.warn("Greeting send failed for {}: {}", userId, e.getMessage());
            }
            return AskResult.fromLead(hello, greet.getEmotion(), false, 0, false, lead)
                    .withMeta(ReplyIntent.GREETING, true, "greeting");
        }

        String bookingFollowUp = bookingFollowUp(tenant, lead, text, replyLocale);
        if (bookingFollowUp != null) {
            ragService.closeTurnMeta(turn, bookingFollowUp, emotion, false, 0, ReplyIntent.BOOKING, true, "deterministic");
            try {
                deliver(turn, sender, bookingFollowUp);
            } catch (RuntimeException e) {
                log.warn("Booking follow-up reply failed for {}: {}", userId, e.getMessage());
            }
            customerMemoryService.remember(tenant, lead, replyLocale, null);
            return AskResult.fromLead(bookingFollowUp, emotion, false, 0, false, lead);
        }

        if (qualifier.wantsBooking(text)) {
            // Guarded action: check availability and ask for explicit YES first.
            AgentActionService.Outcome proposal = agentActionService.proposeBooking(tenant, lead, replyLocale);
            if (proposal != null && proposal.reply != null) {
                ragService.closeTurnMeta(turn, proposal.reply, emotion, false, 0, ReplyIntent.BOOKING, true, "deterministic");
                try {
                    deliver(turn, sender, proposal.reply);
                } catch (RuntimeException e) {
                    log.warn("Booking proposal send failed for {}: {}", userId, e.getMessage());
                }
                customerMemoryService.remember(tenant, lead, replyLocale, null);
                return AskResult.fromLead(proposal.reply, emotion, false, 0, false, lead);
            }
            lead = intakeSettings.clearPending(lead);
            BookingRequest directBooking = conversationService.acceptDirectBooking(tenant, lead, text);
            boolean directConfirmed = directBooking != null
                    && BookingRequest.CONFIRMED.equals(directBooking.getStatus())
                    && directBooking.getSlotStart() != null;
            if (!directConfirmed) {
                lead = conversationService.markHandover(tenant, lead, "booking");
            }
            String customerMsg = directConfirmed
                    ? conversationService.bookingConfirmedMessage(tenant, replyLocale, directBooking.getSlotStart())
                    : conversationService.bookingReceivedMessage(tenant, replyLocale);
            customerMsg = withDeposit(tenant, directBooking, customerMsg);
            ragService.closeTurnMeta(turn, customerMsg, emotion, false, 0, ReplyIntent.BOOKING, true, "deterministic");
            try {
                deliver(turn, sender, customerMsg);
            } catch (RuntimeException e) {
                log.warn("Booking request reply failed for {}: {}", userId, e.getMessage());
            }
            return AskResult.fromLead(customerMsg, emotion, false, 0, false, lead);
        }

        if (intakeSettings.shouldCollect(tenant, lead, text, qualifier)) {
            IntakeSettingsService.Question next = intakeSettings.nextMissing(tenant, lead);
            if (next != null) {
                String question = intakeLine(tenant, next, replyLocale);
                lead = intakeSettings.remember(lead, next.field);
                ragService.closeTurnMeta(turn, question, emotion, false, 0, ReplyIntent.classify(text), true, "clarify");
                try {
                    deliver(turn, sender, question);
                } catch (RuntimeException e) {
                    log.warn("Intake question send failed for {}: {}", userId, e.getMessage());
                }
                return AskResult.fromLead(question, emotion, false, 0, false, lead);
            }
        }

        BookingRequest booking = conversationService.syncBooking(tenant, lead, text, null);
        List<Promotion> activePromos = conversationService.activePromotions(tenant);
        boolean asksPromo = conversationService.asksPromo(text);
        String answerLocale = replyLocale;

        // Always RAG — menu / "First Trial from RM…" prices live in knowledge, not only in Promotion rows.
        // Verified-promo rules are carried in extraInstructions; do not short-circuit past CONTEXT.

        boolean bookingInPlay = booking != null
                && (BookingRequest.COLLECTING.equals(booking.getStatus())
                || BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus())
                || BookingRequest.CONFIRMED.equals(booking.getStatus()));
        boolean allowCache = !conversationService.skipCache(asksPromo, bookingInPlay, lead)
                && !conversationService.asksPrice(text);
        String extra = conversationService.buildExtraInstructions(
                tenant, lead, booking, activePromos, asksPromo, answerLocale);
        String memory = customerMemoryService.contextFor(tenant, userId);
        if (memory != null && !memory.isEmpty()) {
            extra = extra + "\n" + memory;
        }

        // Curated pricing memory wins over the deterministic chunk quote:
        // when memory matches, fall through to RAG where [M] outranks [K].
        boolean memoryMatches = false;
        if (tenantMemoryService != null) {
            try {
                memoryMatches = !tenantMemoryService.search(tenant, text, 1).isEmpty();
            } catch (RuntimeException ignored) {
                memoryMatches = false;
            }
        }
        if (!memoryMatches && conversationService.asksPrice(text)) {
            String quoted = MenuPriceQuote.reply(text, lead == null ? null : lead.getInterestTreatment(),
                    knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()));
            if (quoted != null) {
                ragService.closeTurnMeta(turn, quoted, emotion, false, 0, ReplyIntent.PRICE, true, "deterministic");
                try {
                    deliver(turn, sender, quoted);
                } catch (RuntimeException e) {
                    log.warn("Price reply failed for {}: {}", userId, e.getMessage());
                }
                customerMemoryService.remember(tenant, lead, answerLocale, booking);
                return AskResult.fromLead(quoted, emotion, false, 0, false, lead);
            }
        }

        // Company persona only — no chatbot-agent pick or introduction.
        AskResult result = ragService.ask(tenant, userId, text, extra, allowCache, null, false, turn);
        String spoken = result.getAnswer();
        String answer = conversationService.withoutRepeatBookingAsk(spoken, booking, lead);
        if (booking != null && BookingRequest.CONFIRMED.equals(booking.getStatus())
                && booking.getSlotStart() != null) {
            String confirmed = conversationService.bookingConfirmedMessage(
                    tenant, answerLocale, booking.getSlotStart());
            if (answer == null || answer.trim().isEmpty()) {
                answer = confirmed;
            } else if (!answer.toLowerCase().contains("booked")) {
                answer = confirmed + "\n\n" + answer;
            }
            answer = withDeposit(tenant, booking, answer);
        }
        boolean gating = appProperties.getIntelligence().isConfidenceGatingEnabled()
                && result.getConfidence() >= 0.0d;
        if (gating && result.getConfidence()
                < appProperties.getIntelligence().getHandoverThreshold()) {
            // Too weak to guess: hand over to staff with a summary instead.
            lead = conversationService.markHandover(tenant, lead, "low_confidence");
            String customerMsg = conversationService.customerHandoverMessage(
                    tenant, "low_confidence", answerLocale);
            ragService.closeTurnMeta(turn, customerMsg, result.getEmotion(), result.isCacheHit(),
                    result.getTokensUsed(), ReplyIntent.classify(text), false, "handover");
            try {
                deliver(turn, sender, customerMsg);
            } catch (RuntimeException e) {
                log.warn("Low-confidence handover send failed for {}: {}", userId, e.getMessage());
            }
            conversationService.notifyStaff(tenant,
                    "Low-confidence handover (" + String.format("%.2f", result.getConfidence())
                            + ") for " + userId + " on " + tenant.getCode()
                            + ". Question: " + trimAlert(text)
                            + " | Bot draft (not sent): " + trimAlert(answer));
            customerMemoryService.remember(tenant, lead, answerLocale, booking);
            return result.withLeadAndAnswer(lead, customerMsg);
        }
        boolean turnClosed = false;
        if (gating && result.getConfidence()
                < appProperties.getIntelligence().getClarifyThreshold()) {
            answer = answer + "\n\n" + clarifyLine(answerLocale);
            ragService.closeTurnMeta(turn, answer, result.getEmotion(), result.isCacheHit(),
                    result.getTokensUsed(), ReplyIntent.classify(text), false, "clarify");
            turnClosed = true;
        } else if (result.isLowConfidence()) {
            answer = answer + "\n\n" + localeService.msg("bot.fallback", answerLocale);
        }
        if (!turnClosed && (result.isLowConfidence()
                || (spoken != null && answer != null && !answer.equals(spoken)))) {
            ragService.closeTurnMeta(turn, answer, result.getEmotion(), result.isCacheHit(),
                    result.getTokensUsed(), ReplyIntent.classify(text), result.isDeterministic(),
                    result.isCacheHit() ? "cache" : "answered");
        }
        try {
            deliver(turn, sender, answer);
        } catch (RuntimeException e) {
            // Inbound is already stored + delivery failure is on the row with
            // Retry in portal. Rethrowing requeued the whole webhook, which
            // duplicated the customer turn and could drop it after retries.
            log.warn("Bot reply send failed for {}: {}", userId, e.getMessage());
        }
        customerMemoryService.remember(tenant, lead, answerLocale, booking);
        return result.withLeadAndAnswer(lead, answer);
    }

    private static String clarifyLine(String locale) {
        if ("ms".equals(locale)) {
            return "Boleh beri butiran lanjut supaya saya dapat sahkan dengan tepat?";
        }
        if ("zh".equals(locale)) {
            return "您可以提供更多细节吗？这样我可以更准确地为您确认。";
        }
        return "Could you share a bit more detail so I can confirm this accurately for you?";
    }

    private void markChannel(Lead lead, String userId, String channel) {
        if (lead == null) {
            return;
        }
        String normalized = ChannelRouting.normalize(channel);
        if (normalized != null) {
            // Latest inbound channel wins, so replies go back where the
            // customer just wrote from (a PSID is never a WhatsApp number).
            lead.setChannel(normalized);
            if (!ChannelRouting.WHATSAPP.equals(normalized)
                    && userId != null && userId.equals(lead.getPhone())) {
                lead.setPhone(null);
            }
            return;
        }
        if (lead.getChannel() == null || lead.getChannel().trim().isEmpty()) {
            lead.setChannel(ChannelRouting.isPhoneLike(userId) ? "whatsapp" : null);
        }
    }

    /**
     * A named day gets one short question. A day plus time is saved as a booking request.
     * Returns null when this message should keep the normal reply path.
     */
    private String bookingFollowUp(Tenant tenant, Lead lead, String text, String replyLocale) {
        if (!BookingTalk.aboutBooking(text, lead) || lead == null || blank(lead.getPreferredDay())) {
            return null;
        }
        if (BookingTalk.missingTimeOrVisit(lead)) {
            conversationService.recordStatedBooking(tenant, lead, text);
            String question = BookingTalk.nextQuestion(lead);
            return question.isEmpty() ? null : question;
        }
        if (BookingTalk.readyToList(lead)) {
            conversationService.recordStatedBooking(tenant, lead, text);
            return conversationService.bookingReceivedMessage(tenant, replyLocale);
        }
        return null;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Re-ask a booking field when the customer left it empty or used a bad format. */
    private String invalidIntakeLine(Tenant tenant, String field, String replyLocale) {
        String key = "intake.invalid." + (field == null ? "" : field);
        String hint = localeService.msg(key, replyLocale);
        if (hint == null || hint.isEmpty() || hint.equals(key)) {
            if ("phone".equals(field)) {
                hint = "That doesn't look like a phone number. Please send digits only, e.g. 012-3456789 or +60123456789.";
            } else if ("name".equals(field)) {
                hint = "Please send your name only (for example: Aina).";
            } else if ("age".equals(field)) {
                hint = "Please send your age as a number (for example: 28).";
            } else if ("gender".equals(field)) {
                hint = "Please send your gender (for example: Female or Male).";
            } else if ("location".equals(field)) {
                hint = "Please send your area or city (for example: Petaling Jaya).";
            } else if ("budget".equals(field)) {
                hint = "Please send a budget amount (for example: 500 or RM500-800).";
            } else if ("preferredDay".equals(field)) {
                hint = "Please send a preferred day (for example: Saturday or next Tuesday).";
            } else if ("preferredTime".equals(field)) {
                hint = "Please send a preferred time (for example: 3pm or morning).";
            } else if ("ic".equals(field)) {
                hint = "Please send your 12-digit IC number (for example: 901231-14-5678).";
            } else {
                hint = "That answer is missing or not in the right format. Please try again.";
            }
        }
        IntakeSettingsService.Question question = null;
        if (field != null) {
            for (IntakeSettingsService.Question q : intakeSettings.questions(tenant)) {
                if (field.equals(q.field)) {
                    question = q;
                    break;
                }
            }
        }
        String again = intakeLine(tenant, question, replyLocale);
        if (again == null || again.trim().isEmpty()) {
            return hint;
        }
        return hint + "\n\n" + again;
    }

    private String intakeLine(Tenant tenant, IntakeSettingsService.Question question, String replyLocale) {
        if (question == null || question.label == null) {
            return "";
        }
        if (tenant.getIntakeQuestions() != null && !tenant.getIntakeQuestions().trim().isEmpty()) {
            return question.label;
        }
        String key = "intake." + question.field;
        String translated = localeService.msg(key, replyLocale);
        if (translated == null || translated.equals(key)) {
            return question.label;
        }
        return translated;
    }

    private static String handoverWhere(String channel) {
        if ("facebook".equals(channel)) {
            return "the clinic Facebook page";
        }
        return "the clinic WhatsApp number";
    }

    private static String trimAlert(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }

    private static String safe(String s) {
        return s == null || s.trim().isEmpty() ? "-" : s.trim();
    }
}
