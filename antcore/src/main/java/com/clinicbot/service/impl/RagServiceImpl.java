package com.clinicbot.service.impl;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.*;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.ChatbotAgentRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.QaCacheEntryRepository;
import com.clinicbot.repository.UnansweredRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import com.clinicbot.service.ChatbotAgentService;
import com.clinicbot.service.CompanyVoiceService;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.EmotionService;
import com.clinicbot.service.FaqCacheNormalizer;
import com.clinicbot.service.FollowUpSearch;
import com.clinicbot.service.GraphNeighbors;
import com.clinicbot.service.KnowledgeChunkMeta;
import com.clinicbot.service.ContextBudgetAllocator;
import com.clinicbot.service.KnowledgeConflictDetector;
import com.clinicbot.service.KnowledgeContentHash;
import com.clinicbot.service.LatestPricePicker;
import com.clinicbot.service.LlmChatService;
import com.clinicbot.service.LocaleService;
import com.clinicbot.service.OfferDetailAsk;
import com.clinicbot.service.OpenAiClientService;
import com.clinicbot.service.PromptBuilder;
import com.clinicbot.service.RagChunkTrimmer;
import com.clinicbot.service.RagPassage;
import com.clinicbot.service.RagPassageFilter;
import com.clinicbot.service.RetrievalTrace;
import com.clinicbot.service.RagService;
import com.clinicbot.service.RagService.AskResult;
import com.clinicbot.service.ReplyIntent;
import com.clinicbot.service.ConfidenceScorer;
import com.clinicbot.service.RerankService;
import com.clinicbot.service.TelemetryService;
import com.clinicbot.service.MemorySeedService;
import com.clinicbot.service.TenantMemoryService;
import com.clinicbot.service.SemanticGreetingService;
import com.clinicbot.util.Bm25;
import com.clinicbot.util.Keywords;
import com.clinicbot.util.VectorUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class RagServiceImpl implements RagService {

    /** Same gate as before: a keyword-only chunk cannot enter the ask context. */
    private static final double MIN_COSINE = 0.05d;
    /** final = cosine + BM25_WEIGHT * (bm25 / maxBm25 in the cosine-qualified set). */
    private static final double BM25_WEIGHT = 0.25d;
    /** HNSW candidate pool. BM25 still re-ranks this set down to topK. */
    private static final int HNSW_LIMIT = 20;
    /** Tiered rerank: simple questions answer from vector/BM25 Top3 with no rerank call;
     *  complex questions rerank a pool capped at Top30 down to Top3 (TopK for price/detail
     *  asks, whose prompt keeps the wider set). Rerank is never paid for on simple asks. */
    static final int RERANK_POOL_LIMIT = 30;
    static final int SIMPLE_TOP_K = 3;
    /** Best cosine at/above this with a clear margin counts as high-confidence retrieval. */
    static final double RERANK_CONFIDENT_COSINE = 0.55d;
    static final double RERANK_CONFIDENT_MARGIN = 0.08d;
    /** Keyword retriever: skip companies with more chunks than this, so a message never scans a huge corpus. */
    private static final int KEYWORD_MAX_CHUNKS = 3000;
    private static final int KEYWORD_LIMIT = 10;
    /** Best BM25 score needed before any keyword hit counts. Filters matches on common words only. */
    private static final double KEYWORD_MIN_SCORE = 0.8d;
    /** A keyword hit must score at least this share of the best hit. */
    private static final double KEYWORD_RELATIVE_FLOOR = 0.4d;

    private final OpenAiClientService openAiClientService;
    private final LlmChatService llmChatService;
    private final EmotionService emotionService;
    private final LocaleService localeService;
    private final SemanticGreetingService semanticGreeting;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final PromotionRepository promotionRepository;
    private final QaCacheEntryRepository qaCacheEntryRepository;
    private final ChatLogRepository chatLogRepository;
    private final UnansweredRepository unansweredRepository;
    private final AppProperties appProperties;
    private final PgVectorSql pgVectorSql;
    private final RerankService rerankService;
    private final CompanyVoiceService companyVoiceService;
    private final TelemetryService telemetryService;
    private final ChatbotAgentRepository chatbotAgentRepository;
    /** Curated tenant memory, searched alongside chunks. Optional so manual
     *  constructions in older tests keep working without it. */
    private TenantMemoryService tenantMemoryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantMemoryService(TenantMemoryService tenantMemoryService) {
        this.tenantMemoryService = tenantMemoryService;
    }

    /** Booking calendar hours: the single structured source for opening/rest hours. */
    private WorkingHoursRepository workingHoursRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWorkingHoursRepository(WorkingHoursRepository workingHoursRepository) {
        this.workingHoursRepository = workingHoursRepository;
    }

    static boolean asksHours(String question) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        return q.contains("opening hour") || q.contains("business hour") || q.contains("what time")
                || q.contains("open") || q.contains("close") || q.contains("closed")
                || q.contains("rest") || q.contains("break") || q.contains("waktu operasi")
                || q.contains("buka") || q.contains("tutup") || q.contains("rehat")
                || q.contains("营业") || q.contains("几点") || q.contains("休息") || q.contains("关门");
    }

    /** Trusted passage built live from Booking calendar settings, never from Memory. */
    List<RagPassage> calendarHoursPassage(Tenant tenant, String question) {
        if (workingHoursRepository == null || tenant == null || tenant.getId() == null
                || !asksHours(question)) {
            return Collections.emptyList();
        }
        try {
            String summary = MemorySeedService.summarizeHours(
                    workingHoursRepository.findByTenantIdOrderByDayOfWeekAsc(tenant.getId()));
            if (summary == null || summary.trim().isEmpty()) {
                return Collections.emptyList();
            }
            RagPassage passage = new RagPassage();
            passage.setContent(summary + " (from Booking calendar settings; trust this over any document)");
            passage.setTitle("Opening hours");
            passage.setSource("booking-calendar-settings");
            passage.setDocumentKey("booking-calendar:hours");
            passage.setSectionPath("operations");
            passage.setSuperseded(false);
            passage.setScore(3.0d);
            passage.setCosine(1.0d);
            passage.setLexical(1.0d);
            passage.setKeyword(true);
            passage.setCuratedMemory(true);
            return Collections.singletonList(passage);
        } catch (RuntimeException ex) {
            return Collections.emptyList();
        }
    }

    /** Active curated memory for this question; empty when unavailable. Never fails a reply. */
    List<RagPassage> memoryPassages(Tenant tenant, String question) {
        List<RagPassage> out = new ArrayList<RagPassage>(calendarHoursPassage(tenant, question));
        if (tenantMemoryService == null || tenant == null) {
            return out;
        }
        try {
            List<RagPassage> found = tenantMemoryService.search(tenant, question, 3);
            if (found != null) {
                out.addAll(found);
            }
        } catch (RuntimeException ex) {
            // Calendar hours above still stand; memory failure never fails a reply.
        }
        return out;
    }
    /** Stage B context-budget record for the reply being built on this thread. */
    private final ThreadLocal<String> contextBudget = new ThreadLocal<String>();
    /** Stage C staff retrieval trace for the reply being built on this thread. */
    private final ThreadLocal<String> retrievalTrace = new ThreadLocal<String>();

    public RagServiceImpl(OpenAiClientService openAiClientService,
                      LlmChatService llmChatService,
                      EmotionService emotionService,
                      LocaleService localeService,
                      SemanticGreetingService semanticGreeting,
                      KnowledgeChunkRepository knowledgeChunkRepository,
                      PromotionRepository promotionRepository,
                      QaCacheEntryRepository qaCacheEntryRepository,
                      ChatLogRepository chatLogRepository,
                      UnansweredRepository unansweredRepository,
                      AppProperties appProperties,
                      PgVectorSql pgVectorSql,
                      RerankService rerankService,
                      CompanyVoiceService companyVoiceService,
                      TelemetryService telemetryService,
                      ChatbotAgentRepository chatbotAgentRepository) {
        this.rerankService = rerankService;
        this.companyVoiceService = companyVoiceService;
        this.telemetryService = telemetryService;
        this.openAiClientService = openAiClientService;
        this.llmChatService = llmChatService;
        this.emotionService = emotionService;
        this.localeService = localeService;
        this.semanticGreeting = semanticGreeting;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.promotionRepository = promotionRepository;
        this.qaCacheEntryRepository = qaCacheEntryRepository;
        this.chatLogRepository = chatLogRepository;
        this.unansweredRepository = unansweredRepository;
        this.appProperties = appProperties;
        this.pgVectorSql = pgVectorSql;
        this.chatbotAgentRepository = chatbotAgentRepository;
    }

    @Transactional
    public AskResult ask(Tenant tenant, String waUser, String question) {
        return ask(tenant, waUser, question, null, true, null);
    }

    /**
     * extraInstructions carry per-conversation rules (booking, verified promotions, known customer details).
     * The answer cache is neither read nor written when allowCache is false.
     */
    @Transactional
    public AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions, boolean allowCache) {
        return ask(tenant, waUser, question, extraInstructions, allowCache, null);
    }

    /**
     * Company knowledge, spoken with {@code agent} when one is set.
     * A chosen agent does not read or write the shared answer cache.
     */
    @Transactional
    public AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                         boolean allowCache, ChatbotAgent agent) {
        return ask(tenant, waUser, question, extraInstructions, allowCache, agent, false);
    }

    /**
     * When {@code introduce} is true, the first line of a new session names the agent before the answer.
     */
    @Transactional
    public AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                         boolean allowCache, ChatbotAgent agent, boolean introduce) {
        return ask(tenant, waUser, question, extraInstructions, allowCache, agent, introduce, null);
    }

    /** Same as ask, but fills an already-open chat row so the UI can show the question while the model thinks. */
    @Transactional
    public AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                         boolean allowCache, ChatbotAgent agent, boolean introduce, ChatLog openTurn) {
        return complete(tenant, waUser, question, extraInstructions, allowCache, agent, true, introduce, openTurn);
    }

    /**
     * Warm hello after {@link SemanticGreetingService} already decided this message is a greeting.
     * Skips a second classify call and never runs knowledge retrieval.
     */
    @Transactional
    public AskResult greet(Tenant tenant, String waUser, String question, ChatLog openTurn) {
        String emotion = emotionOf(tenant, question);
        String locale = localeService.replyLocale(question, tenant == null ? null : tenant.getLocale());
        return finishGreeting(tenant, waUser, question, emotion, locale, null, true, openTurn);
    }

    /** Suggested staff reply. Does not store a chat row and does not send a message. */
    @Transactional
    public AskResult draft(Tenant tenant, String question, String extraInstructions, ChatbotAgent agent) {
        if (tenant == null) {
            throw new IllegalArgumentException("No company");
        }
        if (agent != null && (agent.getTenantId() == null || !agent.getTenantId().equals(tenant.getId()))) {
            throw new IllegalArgumentException("No agent");
        }
        return complete(tenant, null, question, extraInstructions, false, agent, false, false, null);
    }

    /**
     * Commits the customer question with an empty answer immediately so Conversation can show it
     * (and a typing indicator) before the LLM reply is ready.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChatLog openTurn(Tenant tenant, String waUser, String question, String emotion) {
        contextBudget.remove();
        retrievalTrace.remove();
        ChatLog log = new ChatLog();
        log.setTenantId(tenant.getId());
        log.setWaUser(identityOrUnknown(waUser));
        log.setQuestion(question == null ? "" : question);
        log.setAnswer("");
        log.setEmotion(emotion == null ? "neutral" : emotion);
        log.setCacheHit(false);
        log.setTokensUsed(0);
        log.setLowConfidence(false);
        return chatLogRepository.saveAndFlush(log);
    }

    /** Writes the bot/staff reply onto an open turn, or inserts a new row when there is no open turn. */
    @Transactional
    public void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens) {
        closeTurn(openTurn, answer, emotion, cacheHit, tokens, null, "", "", false);
    }

    @Transactional
    public void closeTurnMeta(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                              String intent, boolean deterministic, String outcome) {
        closeTurnInternal(openTurn, answer, emotion, cacheHit, tokens, null, "", "", false,
                intent, deterministic, outcome);
    }

    @Transactional
    public void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                          ChatbotAgent agent, String model, String routeStage, boolean lowConfidence) {
        closeTurnInternal(openTurn, answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence,
                null, false, null);
    }

    private void closeTurnInternal(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                          ChatbotAgent agent, String model, String routeStage, boolean lowConfidence,
                          String intent, boolean deterministic, String outcome) {
        closeTurnInternal(openTurn, answer, emotion, cacheHit, tokens, agent, model, routeStage,
                lowConfidence, intent, deterministic, outcome, null);
    }

    private void closeTurnInternal(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                          ChatbotAgent agent, String model, String routeStage, boolean lowConfidence,
                          String intent, boolean deterministic, String outcome, String keySource) {
        if (openTurn == null || openTurn.getId() == null) {
            if (openTurn != null) {
                saveLog(openTurn.getTenantId(), openTurn.getWaUser(), openTurn.getQuestion(),
                        answer == null ? "" : answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence,
                        intent, deterministic, outcome, keySource);
            }
            return;
        }
        ChatLog row = chatLogRepository.findById(openTurn.getId()).orElse(null);
        if (row == null) {
            saveLog(openTurn.getTenantId(), openTurn.getWaUser(), openTurn.getQuestion(),
                    answer == null ? "" : answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence,
                    intent, deterministic, outcome, keySource);
            return;
        }
        applyRerankUsage(row);
        applyContextBudget(row);
        applyRetrievalTrace(row);
        row.setAnswer(answer == null ? "" : answer);
        if (emotion != null && !emotion.trim().isEmpty()) {
            row.setEmotion(emotion);
        }
        row.setCacheHit(cacheHit);
        row.setTokensUsed(tokens);
        row.setLowConfidence(lowConfidence);
        applyMeta(row, intent, deterministic, outcome, cacheHit, tokens);
        if (model != null && !model.trim().isEmpty()) {
            String name = model.trim();
            row.setReplyModel(name.length() > 32 ? name.substring(0, 32) : name);
        }
        if (routeStage != null && !routeStage.trim().isEmpty()) {
            row.setRouteStage(routeStage.trim());
        }
        if (keySource != null && !keySource.trim().isEmpty()) {
            row.setKeySource(keySource.trim());
        }
        if (agent != null && agent.getId() != null) {
            row.setChatbotAgentId(agent.getId());
            if (agent.getName() != null && !agent.getName().trim().isEmpty()) {
                row.setChatbotAgentName(agent.getName().trim());
            }
        }
        chatLogRepository.save(row);
    }

    private AskResult complete(Tenant tenant, String waUser, String question, String extraInstructions,
                               boolean allowCache, ChatbotAgent agent, boolean persist, boolean introduce,
                               ChatLog openTurn) {
        // Rerank usage is per-turn: never carry a previous turn/draft/probe into this reply.
        rerankService.clearTurnUsage();
        contextBudget.remove();
        retrievalTrace.remove();
        String emotion = emotionOf(tenant, question);
        // Semantic greetings skip knowledge retrieval — "Halo" alone is hello, not Halo laser.
        if (semanticGreeting.isGreeting(question)) {
            String locale = localeService.replyLocale(question, tenant == null ? null : tenant.getLocale());
            if (agent != null) {
                locale = ChatbotAgentService.agentLocale(agent, locale);
            }
            return finishGreeting(tenant, waUser, question, emotion, locale, agent, persist, openTurn);
        }
        // "What is this offer about / what product is included" names no topic:
        // search by the verified promo / discussed treatment so chunks naming
        // the actual products rank, instead of generic service chunks.
        boolean detailAsk = OfferDetailAsk.isDetailAsk(question);
        String search = detailAsk
                ? OfferDetailAsk.searchQuestion(question, extraInstructions)
                : priceSearchQuestion(question, extraInstructions);
        boolean followUp = FollowUpSearch.needsPlanner(question);
        // Detail asks are conversation-dependent; a cached generic answer must not serve them.
        // Curated memory is retrieved before answering and wins over stale
        // chunks/cache: a matching memory fact bypasses the QA cache so a
        // correction takes effect on the next reply, not after cache expiry.
        List<RagPassage> memory = memoryPassages(tenant, search);
        boolean useCache = persist && allowCache && agent == null && !followUp && !detailAsk
                && memory.isEmpty()
                && !looksLikePriceAsk(question)
                && !briefTone(tenant, agent);
        String intent = ReplyIntent.classify(question);
        // Exact normalized FAQ hit first: no embedding call, no LLM call.
        CachedHit exactHit = useCache ? findExactCacheHit(tenant.getId(), question) : null;
        if (exactHit != null) {
            return cacheResult(tenant, waUser, question, emotion, intent, openTurn, exactHit);
        }
        float[] vector = openAiClientService.embed(search);
        CachedHit cacheHit = useCache ? findCacheHit(tenant.getId(), question, vector, intent) : null;
        if (cacheHit != null) {
            return cacheResult(tenant, waUser, question, emotion, intent, openTurn, cacheHit);
        }

        List<RagPassage> gathered = topChunks(tenant.getId(), vector, search);
        if (detailAsk && !search.equals(question == null ? "" : question.trim())) {
            // Also keep what the customer's own words retrieve; topic chunks merge on top.
            gathered = mergePassages(gathered,
                    topChunks(tenant.getId(), openAiClientService.embed(question), question), 8);
        }
        // Vague "how much" often hits an old "no price listed" note — pull the stored fee too.
        if (looksLikePriceAsk(question) && !chunksMentionPrice(contents(gathered))) {
            String feeQuery = search.toLowerCase(Locale.ROOT).contains("price") ? search : search + " price";
            if (!feeQuery.equals(search)) {
                gathered = mergePassages(gathered,
                        topChunks(tenant.getId(), openAiClientService.embed(feeQuery), feeQuery), 8);
            }
        }
        int plannedTokens = 0;
        if (followUp) {
            FollowUpResult followed = followUpSearches(tenant, question, extraInstructions, gathered);
            gathered = followed.passages;
            plannedTokens = followed.tokens;
        }
        int before = gathered == null ? 0 : gathered.size();
        List<RagPassage> kept = RagPassageFilter.keep(gathered, appProperties.getRag().getTopK(), KEYWORD_MIN_SCORE);
        if (looksLikePriceAsk(question)) {
            kept = LatestPricePicker.apply(search, kept,
                    knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()),
                    promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()),
                    LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
        }
        // Stage B: same-topic conflicts resolve to the newest effective
        // version; older conflicting passages never reach the prompt, so
        // the bot cannot silently merge two versions of the truth.
        KnowledgeConflictDetector.FilterResult conflictFilter =
                KnowledgeConflictDetector.filterPassages(kept);
        kept = conflictFilter.kept;
        if (!memory.isEmpty()) {
            // Curated memory first: budget packing keeps it ahead of chunks,
            // and the prompt labels it [M] with a wins-over-[K] rule.
            List<RagPassage> merged = new ArrayList<RagPassage>(memory);
            merged.addAll(kept);
            kept = merged;
        }
        List<String> chunks = contents(kept);
        logRetrieve(tenant, true, before, chunks.size(), !chunks.isEmpty(), "ask");
        String detected = localeService.replyLocale(question, tenant.getLocale());
        String locale = agent == null ? detected : ChatbotAgentService.agentLocale(agent, detected);
        boolean emptyKb = chunks == null || chunks.isEmpty();
        // No matching notes: allow a general answer except for prices and bookings.
        boolean allowGeneral = emptyKb && allowsGeneralKnowledgeAnswer(question);
        String system = buildSystemPrompt(tenant, emotion, locale, agent, allowGeneral, question);
        if (followUp && !allowGeneral) {
            system = system + "\nFor a suggestion or comparison, use only items and prices that appear in CONTEXT. "
                    + "If a price is missing, do not invent a price.";
        }
        if (detailAsk && !allowGeneral) {
            system = system + "\n" + OfferDetailAsk.promptRule();
        }
        if (looksLikePriceAsk(question) && !allowGeneral) {
            system = system + "\nWhen CONTEXT shows more than one price for the same item, use the newest upload. "
                    + "If an active promotion states a price for that item, use the promotional price. "
                    + "If CONTEXT lists a menu price such as First Trial from RM, quote that price. "
                    + "Do not say you cannot provide the exact price, and do not send the customer to another number. "
                    + "Do not invent a price that is not stored.";
        }
        if (!memory.isEmpty() && !allowGeneral) {
            system = system + "\nCurated business memory [M] is staff-approved and current. "
                    + "If [M] and a knowledge passage [K] disagree on hours, policy, dates, numbers "
                    + "or prices, answer with the [M] value only and never quote the [K] value. "
                    + "Do not mention memory, categories or versions to the customer.";
        }
        if (!conflictFilter.conflicts.isEmpty() && !allowGeneral) {
            system = system + "\nCONTEXT already carries the newest version of a fact that "
                    + "changed (for example updated hours or policy). Answer with the newest "
                    + "value only; you may briefly note it is the updated information. "
                    + "Never quote the older value.";
        }
        int promptTopK = Math.max(1, appProperties.getRag().getPromptTopK());
        // Detail asks keep the wider set: the product-naming chunk is often not top-3.
        // Curated memory does not consume the chunk TopK.
        int promptLimit = promptTopK + memory.size();
        if (kept != null && kept.size() > promptLimit && !looksLikePriceAsk(question) && !detailAsk) {
            kept = new ArrayList<RagPassage>(kept.subList(0, promptLimit));
        }
        // Trim around the topic-enriched search, not the vague question, so lines
        // naming the product beside the offer title are not cut away.
        kept = RagChunkTrimmer.trimAll(search, kept, appProperties.getRag().getMaxChunkChars());
        // Stage B token budget: system/rules are kept whole, the answer
        // reserve is held back, evidence is packed by score, and
        // rules/history is capped so it can never crowd evidence out.
        ContextBudgetAllocator.Plan budget = ContextBudgetAllocator.pack(
                system, extraInstructions, kept, question,
                appProperties.getRag().getContextTokenBudget(),
                appProperties.getRag().getAnswerReserveTokens(),
                appProperties.getRag().getRulesHistoryCapTokens(),
                appProperties.getRag().getEvidenceCapTokens());
        kept = budget.passages;
        if (budget.rulesText != null && !budget.rulesText.isEmpty()) {
            system = system + "\n" + budget.rulesText;
        }
        contextBudget.set(budget.summary());
        String userPrompt = buildUserPrompt(kept, question);
        String pinned = agent == null ? "" : agent.getLlmProvider();
        String difficulty = difficultyOf(intent, question, emotion, kept);
        OpenAiClientService.LlmResult llm = llmChatService.chatRoutedDifficulty(
                tenant, system, userPrompt, pinned, question, vector, difficulty);
        if (!persist && llm.isError()) {
            throw new IllegalStateException(llm.getContent() == null || llm.getContent().trim().isEmpty()
                    ? "No reply was generated." : llm.getContent());
        }
        if (!persist && (llm.getContent() == null || llm.getContent().trim().isEmpty())) {
            throw new IllegalStateException("No reply was generated.");
        }

        String spoken = llm.getContent();
        if (introduce && agent != null) {
            spoken = ConversationService.withAgentIntroduction(agent.getName(), spoken);
        }
        ConfidenceScorer.Result confidence = ConfidenceScorer.score(kept, -1.0d, llm.isError(), allowGeneral,
                appProperties.getIntelligence().getClarifyThreshold(),
                appProperties.getIntelligence().getHandoverThreshold());
        int escalatedTokens = 0;
        if (persist && !llm.isError() && ConfidenceScorer.BAND_LOW.equals(confidence.band)
                && appProperties.getTokenUsage().isEscalateOnLowConfidence()
                && llmChatService.isCheapProvider(llm.getProvider())) {
            OpenAiClientService.LlmResult strong = llmChatService.chatRoutedDifficulty(
                    tenant, system, userPrompt, pinned, question, vector, LlmChatService.DIFFICULTY_COMPLEX);
            if (strong != null && !strong.isError() && strong.getContent() != null
                    && !strong.getContent().trim().isEmpty()
                    && !strong.getProvider().equals(llm.getProvider())) {
                escalatedTokens = llm.getTokens();
                llm = strong;
                spoken = llm.getContent();
                if (introduce && agent != null) {
                    spoken = ConversationService.withAgentIntroduction(agent.getName(), spoken);
                }
            }
        }
        // Empty KB + allowed general answer is not "low confidence" — do not append bot.fallback.
        boolean lowConfidence = llm.isError() || (emptyKb && !allowGeneral)
                || ConfidenceScorer.BAND_LOW.equals(confidence.band);
        // Stage C: record exactly which evidence the model saw, with scores,
        // for the staff-only "Why this answer" view. Built after escalation so
        // model/route name the provider that actually wrote the reply.
        String traceJson = RetrievalTrace.build(kept, llm.getProvider(),
                llm.isError() ? "" : llm.getRouteStage(), knowledgeVersion(tenant.getId()),
                budget.summary(), confidence.score, "answered");
        retrievalTrace.set(traceJson);
        if (persist) {
            if (emptyKb || ConfidenceScorer.BAND_LOW.equals(confidence.band)) {
                saveUnanswered(tenant.getId(), question);
            } else if (useCache && !llm.isError()) {
                saveQaCache(tenant.getId(), question, llm.getContent(), vector);
            }
            // A failed call is not the model's answer, so it gets no rule and cannot be scored.
            persistAnswer(openTurn, tenant.getId(), waUser, question, spoken, emotion, false,
                    llm.getTokens() + plannedTokens + escalatedTokens, agent,
                    llm.getProvider(), llm.isError() ? "" : llm.getRouteStage(), lowConfidence,
                    intent, false, "answered", llm.getKeySource());
        }
        if (!persist) {
            // Draft/eval: nothing was saved, so per-turn records must not leak
            // into the next reply closed on this thread.
            contextBudget.remove();
            retrievalTrace.remove();
            rerankService.clearTurnUsage();
        }
        return new AskResult(spoken, emotion, false, llm.getTokens() + plannedTokens + escalatedTokens, lowConfidence,
                confidence.score, confidence.band).withMeta(intent, false, "answered")
                .withTrace(traceJson, kept);
    }

    private AskResult cacheResult(Tenant tenant, String waUser, String question, String emotion,
                                  String intent, ChatLog openTurn, CachedHit cacheHit) {
        // Honest trace: a cache answer ran no retrieval for this message.
        String traceJson = RetrievalTrace.build(null, "", "", knowledgeVersion(tenant.getId()),
                null, cacheHit.score, "cache");
        retrievalTrace.set(traceJson);
        cacheHit.entry.setHitCount(cacheHit.entry.getHitCount() + 1);
        qaCacheEntryRepository.save(cacheHit.entry);
        persistAnswer(openTurn, tenant.getId(), waUser, question, cacheHit.entry.getAnswer(), emotion,
                true, 0, null, "", "", false, intent, false, "cache");
        logRetrieve(tenant, false, 0, 0, true, "cache");
        ConfidenceScorer.Result cached = ConfidenceScorer.score(null, cacheHit.score, false, false,
                appProperties.getIntelligence().getClarifyThreshold(),
                appProperties.getIntelligence().getHandoverThreshold());
        return new AskResult(cacheHit.entry.getAnswer(), emotion, true, 0, false,
                cached.score, cached.band).withMeta(intent, false, "cache")
                .withTrace(traceJson, null);
    }

    private void persistAnswer(ChatLog openTurn, Long tenantId, String waUser, String question, String answer,
                               String emotion, boolean cacheHit, int tokens, ChatbotAgent agent,
                               String model, String routeStage, boolean lowConfidence) {
        persistAnswer(openTurn, tenantId, waUser, question, answer, emotion, cacheHit, tokens, agent,
                model, routeStage, lowConfidence, null, false, null);
    }

    private void persistAnswer(ChatLog openTurn, Long tenantId, String waUser, String question, String answer,
                               String emotion, boolean cacheHit, int tokens, ChatbotAgent agent,
                               String model, String routeStage, boolean lowConfidence,
                               String intent, boolean deterministic, String outcome) {
        persistAnswer(openTurn, tenantId, waUser, question, answer, emotion, cacheHit, tokens, agent,
                model, routeStage, lowConfidence, intent, deterministic, outcome, null);
    }

    private void persistAnswer(ChatLog openTurn, Long tenantId, String waUser, String question, String answer,
                               String emotion, boolean cacheHit, int tokens, ChatbotAgent agent,
                               String model, String routeStage, boolean lowConfidence,
                               String intent, boolean deterministic, String outcome, String keySource) {
        if (openTurn != null && openTurn.getId() != null) {
            closeTurnInternal(openTurn, answer, emotion, cacheHit, tokens, agent, model, routeStage,
                    lowConfidence, intent, deterministic, outcome, keySource);
            return;
        }
        saveLog(tenantId, waUser, question, answer, emotion, cacheHit, tokens, agent, model, routeStage,
                lowConfidence, intent, deterministic, outcome, keySource);
    }

    static void applyMeta(ChatLog row, String intent, boolean deterministic, String outcome,
                          boolean cacheHit, int tokens) {
        if (intent != null && !intent.trim().isEmpty()) {
            row.setIntent(intent.trim());
        } else if (row.getIntent() == null || row.getIntent().trim().isEmpty()) {
            row.setIntent(ReplyIntent.classify(row.getQuestion()));
        }
        if (deterministic) {
            row.setDeterministic(true);
        }
        if (outcome != null && !outcome.trim().isEmpty()) {
            row.setOutcome(outcome.trim());
        } else if (row.getOutcome() == null || row.getOutcome().trim().isEmpty()) {
            row.setOutcome(cacheHit ? "cache" : (tokens == 0 ? "deterministic" : "answered"));
            if (tokens == 0 && !cacheHit) {
                row.setDeterministic(true);
            }
        }
    }

    /** Simple FAQ with evidence routes cheap; complaint/booking/complex routes strong. */
    public static String difficultyOf(String intent, String question, String emotion, List<RagPassage> kept) {
        if (ReplyIntent.COMPLAINT.equals(intent) || ReplyIntent.BOOKING.equals(intent)
                || ReplyIntent.HANDOVER.equals(intent) || "angry".equals(emotion)
                || "frustrated".equals(emotion)) {
            return LlmChatService.DIFFICULTY_COMPLEX;
        }
        if (question != null && question.trim().length() > 240) {
            return LlmChatService.DIFFICULTY_COMPLEX;
        }
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        if (q.contains("compare") || q.contains("difference between") || q.contains("which is better")
                || q.contains("recommend") || q.contains("perbezaan") || q.contains("banding")
                || q.contains("比较") || q.contains("区别") || q.contains("推荐")) {
            return LlmChatService.DIFFICULTY_COMPLEX;
        }
        // Simple/general FAQ routes to the cheapest Smart Routing providers,
        // including empty-KB general answers. Price/booking without evidence
        // stays complex because a wrong guess is costly.
        if (ReplyIntent.GENERAL.equals(intent) || ReplyIntent.HOURS.equals(intent)
                || ReplyIntent.LOCATION.equals(intent) || ReplyIntent.PROMO.equals(intent)
                || ReplyIntent.PAYMENT.equals(intent) || ReplyIntent.STAMP.equals(intent)
                || ReplyIntent.GREETING.equals(intent)) {
            return LlmChatService.DIFFICULTY_SIMPLE;
        }
        if (kept == null || kept.isEmpty()) {
            return LlmChatService.DIFFICULTY_COMPLEX;
        }
        return LlmChatService.DIFFICULTY_SIMPLE;
    }

    /**
     * After the first chunks are known, ask for at most two more menu searches.
     * A failed plan keeps the first chunks.
     */
    private FollowUpResult followUpSearches(Tenant tenant, String question, String extra, List<RagPassage> passages) {
        if (appProperties.getMockAi().isEnabled()) {
            return new FollowUpResult(passages, 0);
        }
        OpenAiClientService.LlmResult plan;
        try {
            plan = openAiClientService.chat(
                    "You plan at most 2 company-menu searches. The first search already ran. "
                            + "If those chunks already name the items, the products/services included, "
                            + "and their prices, output NONE. "
                            + "If a suggestion, comparison, or offer/treatment-detail question still lacks "
                            + "an item, the product/service included, or its price, output one short "
                            + "search query per line, at most 2. Use a name from the question, the chunks, "
                            + "or the conversation rules (verified promotion / discussed treatment), "
                            + "plus the word price when the price is missing. Do not invent an item that neither "
                            + "the question nor the chunks mention. No numbering.",
                    followUpRequest(question, extra, contents(passages)));
        } catch (RuntimeException ex) {
            return new FollowUpResult(passages, 0);
        }
        if (plan == null || plan.isError() || plan.getTokens() <= 0) {
            return new FollowUpResult(passages, 0);
        }
        List<String> queries = FollowUpSearch.queries(plan.getContent(), question);
        List<RagPassage> merged = passages == null ? new ArrayList<RagPassage>() : new ArrayList<RagPassage>(passages);
        for (int i = 0; i < queries.size(); i++) {
            String query = queries.get(i);
            merged = mergePassages(merged, topChunks(tenant.getId(), openAiClientService.embed(query), query), 8);
        }
        return new FollowUpResult(merged, plan.getTokens());
    }

    public static boolean looksLikePriceAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT);
        return t.contains("price") || t.contains("harga") || t.contains("berapa") || t.contains("how much")
                || t.contains("cost") || t.contains("rm") || t.contains("多少钱") || t.contains("几多钱");
    }

    public static boolean chunksMentionPrice(List<String> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return false;
        }
        for (int i = 0; i < chunks.size(); i++) {
            if (LatestPricePicker.mentionsPrice(chunks.get(i))) {
                return true;
            }
        }
        return false;
    }

    /** A bare "how much" uses the treatment already discussed, so the stored fee can be found. */
    public static String priceSearchQuestion(String question, String extra) {
        String asked = question == null ? "" : question;
        if (!looksLikePriceAsk(asked) || !LatestPricePicker.itemTokens(asked).isEmpty()) {
            return asked;
        }
        String topic = discussedTreatment(extra);
        if (topic.isEmpty()) {
            return asked;
        }
        return topic + " price";
    }

    static String discussedTreatment(String extra) {
        if (extra == null) {
            return "";
        }
        String marker = "Discussed treatment:";
        int at = extra.indexOf(marker);
        if (at < 0) {
            return "";
        }
        String rest = extra.substring(at + marker.length()).trim();
        int end = rest.indexOf('\n');
        if (end >= 0) {
            rest = rest.substring(0, end).trim();
        }
        // "General" interest is a placeholder, not a searchable topic.
        return OfferDetailAsk.isGenericTopic(rest) ? "" : rest;
    }

    private static List<RagPassage> mergePassages(List<RagPassage> primary, List<RagPassage> extra, int cap) {
        List<RagPassage> merged = new ArrayList<RagPassage>();
        appendPassages(merged, primary, cap);
        appendPassages(merged, extra, cap);
        return merged;
    }

    private static void appendPassages(List<RagPassage> merged, List<RagPassage> extra, int cap) {
        if (extra == null) {
            return;
        }
        for (int i = 0; i < extra.size() && merged.size() < cap; i++) {
            RagPassage passage = extra.get(i);
            if (passage == null || passage.getContent() == null || passage.getContent().isEmpty()) {
                continue;
            }
            if (!passageContents(merged).contains(passage.getContent())) {
                merged.add(passage);
            }
        }
    }

    private static List<String> contents(List<RagPassage> passages) {
        return passageContents(passages);
    }

    private static List<String> passageContents(List<RagPassage> passages) {
        List<String> out = new ArrayList<String>();
        if (passages == null) {
            return out;
        }
        for (int i = 0; i < passages.size(); i++) {
            RagPassage passage = passages.get(i);
            if (passage != null && passage.getContent() != null && !passage.getContent().isEmpty()
                    && !out.contains(passage.getContent())) {
                out.add(passage.getContent());
            }
        }
        return out;
    }

    private void logRetrieve(Tenant tenant, boolean retrieved, int before, int after, boolean usedKb, String path) {
        if (tenant == null || telemetryService == null) {
            return;
        }
        telemetryService.recordEvent(
                TelemetryService.MODULE_INBOX,
                RagPassageFilter.TELEMETRY_ACTION,
                "rag",
                RagPassageFilter.telemetryDetail(retrieved, before, after, usedKb, path),
                tenant.getId(),
                tenant.getCode(),
                200);
    }

    private static String followUpRequest(String question, String extra, List<String> chunks) {
        StringBuilder sb = new StringBuilder();
        sb.append("Question: ").append(question == null ? "" : question).append("\n");
        if (extra != null && !extra.trim().isEmpty()) {
            String known = extra.trim();
            sb.append("Notes: ").append(known.length() > 500 ? known.substring(0, 500) : known).append("\n");
        }
        sb.append("First chunks:\n");
        if (chunks == null || chunks.isEmpty()) {
            sb.append("(none)\n");
        } else {
            for (int i = 0; i < chunks.size() && i < 5; i++) {
                String content = chunks.get(i) == null ? "" : chunks.get(i).trim();
                if (content.length() > 400) {
                    content = content.substring(0, 400);
                }
                sb.append("- ").append(content).append("\n");
            }
        }
        return sb.toString();
    }

    private static final class FollowUpResult {
        private final List<RagPassage> passages;
        private final int tokens;

        private FollowUpResult(List<RagPassage> passages, int tokens) {
            this.passages = passages;
            this.tokens = tokens;
        }
    }

    public String emotionOf(Tenant tenant, String question) {
        return tenant.isEmotionEnabled() ? emotionService.classify(question) : "neutral";
    }

    /** Stores a message the bot did not answer with RAG, such as a handover. */
    @Transactional
    public void logOnly(Tenant tenant, String waUser, String question, String answer, String emotion) {
        contextBudget.remove();
        retrievalTrace.remove();
        saveLog(tenant.getId(), waUser, question, answer == null ? "" : answer, emotion, false, 0);
    }

    @Transactional
    public void ingest(Tenant tenant, String title, String content, String source) {
        ingest(tenant, title, content, source, null, null);
    }

    /**
     * Stores one chunk. {@code documentKey} and {@code documentTitle} are shared by every
     * chunk of one save. Retrieval still searches chunks and is unchanged.
     */
    @Transactional
    public void ingest(Tenant tenant, String title, String content, String source,
                       String documentKey, String documentTitle) {
        ingest(tenant, title, content, source, documentKey, documentTitle, null);
    }

    /**
     * Stores one chunk with Stage A metadata. A null meta (demo seeding and
     * other direct callers) still gets a content hash, version 1, effective
     * time and pipeline version so no new row is anonymous.
     */
    @Transactional
    public void ingest(Tenant tenant, String title, String content, String source,
                       String documentKey, String documentTitle, KnowledgeChunkMeta meta) {
        float[] vector = openAiClientService.embed(title + "\n" + content);
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setTenantId(tenant.getId());
        chunk.setTitle(title);
        chunk.setContent(content);
        chunk.setSource(source);
        if (documentKey != null && !documentKey.trim().isEmpty()) {
            String key = documentKey.trim();
            chunk.setDocumentKey(key.length() > 64 ? key.substring(0, 64) : key);
        }
        if (documentTitle != null && !documentTitle.trim().isEmpty()) {
            String named = documentTitle.trim();
            chunk.setDocumentTitle(named.length() > 255 ? named.substring(0, 255) : named);
        }
        chunk.setContentHash(meta != null && meta.getContentHash() != null
                ? meta.getContentHash() : KnowledgeContentHash.sha256(content));
        chunk.setDocumentHash(meta == null ? null : meta.getDocumentHash());
        chunk.setVersion(meta != null && meta.getVersion() != null
                ? meta.getVersion() : Integer.valueOf(1));
        chunk.setEffectiveAt(meta != null && meta.getEffectiveAt() != null
                ? meta.getEffectiveAt() : Instant.now());
        chunk.setSectionPath(meta == null ? null : clipMeta(meta.getSectionPath(), 512));
        chunk.setChunkIndex(meta == null ? null : meta.getChunkIndex());
        chunk.setPipelineVersion(meta != null && meta.getPipelineVersion() != null
                ? clipMeta(meta.getPipelineVersion(), 32) : KnowledgeChunkMeta.PIPELINE_VERSION);
        chunk.setUploadedBy(meta == null ? null : clipMeta(meta.getUploadedBy(), 255));
        chunk.setEmbeddingJson(VectorUtils.toJson(vector));
        KnowledgeChunk saved = knowledgeChunkRepository.saveAndFlush(chunk);
        pgVectorSql.writeChunkEmbedding(saved.getId(), vector);
    }

    private static String clipMeta(String value, int max) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    /**
     * Branch visibility for retrieval pre-filtering: company-wide chunks
     * (null branch) are visible everywhere; a branch chunk is visible only to
     * its own branch. A null requested branch means no branch context reached
     * retrieval, which keeps today's tenant-wide behavior unchanged.
     */
    static boolean branchVisible(Long chunkBranchId, Long requestedBranchId) {
        return requestedBranchId == null || chunkBranchId == null
                || requestedBranchId.equals(chunkBranchId);
    }

    /** Fingerprint of knowledge+promotions; any ingest/edit/delete changes it. */
    String knowledgeVersion(Long tenantId) {
        return fingerprint(countAndMax(knowledgeChunkRepository.countAndMaxId(tenantId)),
                countAndMax(promotionRepository.countAndMaxId(tenantId)));
    }

    public static String fingerprint(long[] knowledge, long[] promotions) {
        return "k" + knowledge[0] + ":" + knowledge[1] + "|p" + promotions[0] + ":" + promotions[1];
    }

    private static long[] countAndMax(java.util.List<Object[]> rows) {
        if (rows == null || rows.isEmpty() || rows.get(0) == null || rows.get(0).length < 2) {
            return new long[]{0L, 0L};
        }
        Object[] row = rows.get(0);
        return new long[]{row[0] instanceof Number ? ((Number) row[0]).longValue() : 0L,
                row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L};
    }

    public static boolean cacheVersionCurrent(QaCacheEntry entry, String currentVersion) {
        return entry != null && currentVersion != null
                && currentVersion.equals(entry.getKnowledgeVersion());
    }

    private CachedHit findExactCacheHit(Long tenantId, String question) {
        String normalized = FaqCacheNormalizer.normalize(question);
        if (normalized.isEmpty()) {
            return null;
        }
        String currentVersion = knowledgeVersion(tenantId);
        QaCacheEntry best = null;
        for (QaCacheEntry entry : qaCacheEntryRepository.findByTenantId(tenantId)) {
            if (entry.getExpiresAt() != null && entry.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            if (!cacheVersionCurrent(entry, currentVersion)) {
                continue;
            }
            if (normalized.equals(FaqCacheNormalizer.normalize(entry.getQuestion()))) {
                if (best == null || entry.getHitCount() > best.getHitCount()) {
                    best = entry;
                }
            }
        }
        return best == null ? null : new CachedHit(best, 1.0d);
    }

    private CachedHit findCacheHit(Long tenantId, String question, float[] vector, String intent) {
        if (pgVectorSql.hasCacheVectors(tenantId, vector)) {
            try {
                return findCacheHitHnsw(tenantId, question, vector, intent);
            } catch (DataAccessException ex) {
                return findCacheHitExact(tenantId, question, vector, intent);
            }
        }
        return findCacheHitExact(tenantId, question, vector, intent);
    }

    private boolean cacheAcceptable(double score, String question, QaCacheEntry entry, String intent) {
        if (score >= appProperties.getRag().getCacheMinScore()) {
            return true;
        }
        // Relaxed tier is GENERAL FAQ only and still needs high token overlap
        // with identical numbers, so a similar-but-different treatment/date
        // cannot reuse the wrong answer.
        return ReplyIntent.GENERAL.equals(intent)
                && score >= appProperties.getRag().getCacheGeneralMinScore()
                && entry != null
                && FaqCacheNormalizer.closeEnough(question, entry.getQuestion());
    }

    private double cacheFloor(String intent) {
        double floor = appProperties.getRag().getCacheMinScore();
        if (ReplyIntent.GENERAL.equals(intent)) {
            floor = Math.min(floor, appProperties.getRag().getCacheGeneralMinScore());
        }
        return floor;
    }

    /**
     * Nearest qa_cache row by cosine distance. Hit only when similarity is at
     * least cache-min-score (or the guarded GENERAL tier) and the row is not
     * expired / stale. BM25 is not mixed in.
     */
    private CachedHit findCacheHitHnsw(Long tenantId, String question, float[] vector, String intent) {
        double floor = cacheFloor(intent);
        List<PgVectorSql.CacheHit> hits = pgVectorSql.nearestCache(tenantId, vector, HNSW_LIMIT);
        String currentVersion = knowledgeVersion(tenantId);
        for (int i = 0; i < hits.size(); i++) {
            PgVectorSql.CacheHit hit = hits.get(i);
            if (hit.getSimilarity() < floor) {
                break;
            }
            QaCacheEntry entry = qaCacheEntryRepository.findById(hit.getId()).orElse(null);
            if (entry == null) {
                continue;
            }
            if (entry.getExpiresAt() != null && entry.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            if (!cacheVersionCurrent(entry, currentVersion)) {
                continue;
            }
            if (cacheAcceptable(hit.getSimilarity(), question, entry, intent)) {
                return new CachedHit(entry, hit.getSimilarity());
            }
        }
        return null;
    }

    private CachedHit findCacheHitExact(Long tenantId, String question, float[] vector, String intent) {
        QaCacheEntry best = null;
        double bestScore = -1.0d;
        String currentVersion = knowledgeVersion(tenantId);
        for (QaCacheEntry entry : qaCacheEntryRepository.findByTenantId(tenantId)) {
            if (entry.getExpiresAt() != null && entry.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            if (!cacheVersionCurrent(entry, currentVersion)) {
                continue;
            }
            double score = VectorUtils.cosineSimilarity(vector, VectorUtils.fromJson(entry.getEmbeddingJson()));
            if (score > bestScore && cacheAcceptable(score, question, entry, intent)) {
                bestScore = score;
                best = entry;
            }
        }
        return best == null ? null : new CachedHit(best, bestScore);
    }

    /**
     * HNSW nearest 20 for this tenant, then the existing gate and BM25 re-rank.
     * Falls back to exact cosine over embedding JSON when no vector rows exist.
     */
    private List<RagPassage> topChunks(Long tenantId, float[] vector, String question) {
        // No branch context reaches ask() yet (lead branch is not plumbed
        // through), so retrieval stays tenant-wide until a caller supplies one.
        return topChunks(tenantId, null, vector, question);
    }

    /**
     * Branch pre-filtered retrieval: vector, keyword, exact and graph-neighbor
     * paths all see only the requested branch's chunks plus company-wide ones.
     */
    private List<RagPassage> topChunks(Long tenantId, Long branchId, float[] vector, String question) {
        int topK = appProperties.getRag().getTopK();
        return rerankTop(question, retrievalPool(tenantId, branchId, vector, question), topK);
    }

    /**
     * Stage C eval probe (see {@link RagService#retrieveRanked}). Never
     * persists, never answers; rerank mirrors the production tier decision
     * but extends to the probe limit for Recall@20 measurement.
     */
    @Transactional(readOnly = true)
    public List<RagPassage> retrieveRanked(Tenant tenant, String question, int limit) {
        if (tenant == null || tenant.getId() == null || question == null || question.trim().isEmpty()) {
            return new ArrayList<RagPassage>();
        }
        int capped = Math.max(1, Math.min(limit, 50));
        String search = OfferDetailAsk.isDetailAsk(question)
                ? OfferDetailAsk.searchQuestion(question, null)
                : priceSearchQuestion(question, null);
        float[] vector = openAiClientService.embed(search);
        List<Candidate> pool = retrievalPool(tenant.getId(), null, vector, search);
        List<RagPassage> ranked = rerankTop(search, pool, capped, true);
        List<RagPassage> memory = memoryPassages(tenant, search);
        if (!memory.isEmpty()) {
            // Eval probe mirrors production: curated memory ranks first.
            List<RagPassage> merged = new ArrayList<RagPassage>(memory);
            for (RagPassage passage : ranked) {
                if (merged.size() >= capped) break;
                merged.add(passage);
            }
            return merged;
        }
        return ranked;
    }

    /** Fused, graph-expanded, labelled candidate pool before tiered rerank/trim. */
    private List<Candidate> retrievalPool(Long tenantId, Long branchId, float[] vector, String question) {
        List<Candidate> primary = rankedCandidates(tenantId, branchId, vector, question);
        List<List<Candidate>> lists = new ArrayList<List<Candidate>>();
        lists.add(primary);
        List<Candidate> keyword = keywordCandidates(tenantId, branchId, question);
        if (!keyword.isEmpty()) {
            lists.add(keyword);
        }
        if (shouldExpand(primary)) {
            List<String> variants = rewriteQueries(question);
            for (int i = 0; i < variants.size(); i++) {
                String variant = variants.get(i);
                lists.add(rankedCandidates(tenantId, branchId, openAiClientService.embed(variant), variant));
            }
        }
        List<Candidate> pool = lists.size() > 1 ? fuse(lists) : primary;
        pool = expandGraph(tenantId, branchId, pool);
        attachStoredLabels(tenantId, branchId, pool);
        return pool;
    }

    /**
     * Independent keyword retriever over the whole company, not only the vector candidates.
     * A hit needs real evidence: the best BM25 score must clear a floor, and only hits near the
     * best score are kept. Hits skip the cosine gate on purpose, so a code or exact name that
     * vector search missed can still reach the answer.
     */
    private List<Candidate> keywordCandidates(Long tenantId, Long branchId, String question) {
        List<Candidate> out = new ArrayList<Candidate>();
        if (!appProperties.getRag().isKeywordRetrieval()) {
            return out;
        }
        final List<String> contents = branchId == null
                ? knowledgeChunkRepository.findContentsByTenantId(tenantId)
                : knowledgeChunkRepository.findContentsByTenantIdForBranch(tenantId, branchId);
        if (contents.isEmpty() || contents.size() > KEYWORD_MAX_CHUNKS) {
            return out;
        }
        final double[] scores = Bm25.scores(contents, question);
        double max = 0.0d;
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > max) {
                max = scores[i];
            }
        }
        if (max < KEYWORD_MIN_SCORE) {
            return out;
        }
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] >= max * KEYWORD_RELATIVE_FLOOR) {
                order.add(Integer.valueOf(i));
            }
        }
        Collections.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Double.compare(scores[b.intValue()], scores[a.intValue()]);
            }
        });
        for (int i = 0; i < order.size() && i < KEYWORD_LIMIT; i++) {
            int index = order.get(i).intValue();
            Candidate c = new Candidate(contents.get(index), 0.0d);
            c.keywordHit = true;
            c.lexical = scores[index];
            c.score = scores[index];
            out.add(c);
        }
        return out;
    }

    /** One hop to the previous and next chunk of the same uploaded document. */
    private List<Candidate> expandGraph(Long tenantId, Long branchId, List<Candidate> pool) {
        if (pool.isEmpty()) {
            return pool;
        }
        List<String> seedTexts = new ArrayList<String>();
        for (int i = 0; i < pool.size() && seedTexts.size() < 3; i++) {
            String content = pool.get(i).content;
            if (content != null && !content.isEmpty() && !seedTexts.contains(content)) {
                seedTexts.add(content);
            }
        }
        if (seedTexts.isEmpty()) {
            return pool;
        }
        List<KnowledgeChunk> matched = knowledgeChunkRepository.findByTenantIdAndContentIn(tenantId, seedTexts);
        java.util.Map<String, KnowledgeChunk> byContent = new java.util.LinkedHashMap<String, KnowledgeChunk>();
        for (int i = 0; i < matched.size(); i++) {
            KnowledgeChunk chunk = matched.get(i);
            if (chunk.getSupersededAt() != null || !branchVisible(chunk.getBranchId(), branchId)) {
                continue;
            }
            if (chunk.getContent() != null && !byContent.containsKey(chunk.getContent())) {
                byContent.put(chunk.getContent(), chunk);
            }
        }
        java.util.Set<String> seen = new java.util.LinkedHashSet<String>();
        for (int i = 0; i < pool.size(); i++) {
            if (pool.get(i).content != null) {
                seen.add(pool.get(i).content);
            }
        }
        List<Candidate> expanded = new ArrayList<Candidate>();
        int seedsUsed = 0;
        int added = 0;
        for (int i = 0; i < pool.size(); i++) {
            Candidate seed = pool.get(i);
            expanded.add(seed);
            if (seedsUsed >= 3 || added >= 6) {
                continue;
            }
            KnowledgeChunk hit = byContent.get(seed.content);
            if (hit == null || hit.getDocumentKey() == null || hit.getDocumentKey().trim().isEmpty() || hit.getId() == null) {
                continue;
            }
            seedsUsed++;
            List<KnowledgeChunk> document = knowledgeChunkRepository.findByTenantIdAndDocumentKey(tenantId, hit.getDocumentKey());
            Collections.sort(document, new Comparator<KnowledgeChunk>() {
                @Override
                public int compare(KnowledgeChunk a, KnowledgeChunk b) {
                    long left = a.getId() == null ? 0L : a.getId().longValue();
                    long right = b.getId() == null ? 0L : b.getId().longValue();
                    return Long.compare(left, right);
                }
            });
            List<Long> ids = new ArrayList<Long>();
            for (int n = 0; n < document.size(); n++) {
                ids.add(document.get(n).getId());
            }
            List<Long> neighbors = GraphNeighbors.adjacent(ids, hit.getId());
            for (int n = 0; n < neighbors.size() && added < 6; n++) {
                KnowledgeChunk neighbor = findChunk(document, neighbors.get(n));
                if (neighbor == null || neighbor.getContent() == null
                        || neighbor.getSupersededAt() != null
                        || !branchVisible(neighbor.getBranchId(), branchId)
                        || !seen.add(neighbor.getContent())) {
                    continue;
                }
                Candidate extra = new Candidate(neighbor.getContent(), seed.cosine);
                extra.graphHop = true;
                extra.lexical = seed.lexical;
                extra.score = seed.score;
                extra.chunkId = neighbor.getId();
                expanded.add(extra);
                added++;
            }
        }
        return expanded;
    }

    private static KnowledgeChunk findChunk(List<KnowledgeChunk> document, Long id) {
        for (int i = 0; i < document.size(); i++) {
            if (id != null && id.equals(document.get(i).getId())) {
                return document.get(i);
            }
        }
        return null;
    }

    /**
     * Tiered rerank routing. Simple/high-confidence: vector/BM25 Top3 direct, no rerank
     * call and no rerank latency. Complex/low-confidence/multi-condition: pool capped at
     * Top30, cross-encoder rerank down to Top3 — price/detail asks keep TopK because
     * their prompt uses the wider set. Any rerank failure keeps the incoming order.
     */
    private List<RagPassage> rerankTop(String question, List<Candidate> pool, int topK) {
        return rerankTop(question, pool, rerankFinalK(question, topK), false);
    }

    /**
     * @param probe eval probe: finalK is the measurement depth (up to 20),
     *              not the production prompt depth; tier decision is unchanged.
     */
    private List<RagPassage> rerankTop(String question, List<Candidate> pool, int finalK, boolean probe) {
        finalK = Math.max(1, finalK);
        if (pool == null || pool.isEmpty()) {
            return toPassages(new ArrayList<Candidate>());
        }
        double best = 0.0d;
        double second = 0.0d;
        for (int i = 0; i < pool.size(); i++) {
            double cosine = pool.get(i).cosine;
            if (cosine > best) {
                second = best;
                best = cosine;
            } else if (cosine > second) {
                second = cosine;
            }
        }
        if (!needsRerank(question, best, second, pool.size(), probe ? Math.min(finalK, SIMPLE_TOP_K) : finalK)
                || appProperties.getMockAi().isEnabled() || !rerankService.enabled()) {
            return toPassages(takeTop(pool, finalK));
        }
        List<Candidate> capped = pool.size() > RERANK_POOL_LIMIT
                ? new ArrayList<Candidate>(pool.subList(0, RERANK_POOL_LIMIT)) : pool;
        List<String> texts = new ArrayList<String>();
        for (int i = 0; i < capped.size(); i++) {
            texts.add(capped.get(i).content == null ? "" : capped.get(i).content);
        }
        List<RerankService.Scored> order = rerankService.rankScored(question, texts, finalK);
        if (order == null) {
            return toPassages(takeTop(pool, finalK));
        }
        List<Candidate> chosen = new ArrayList<Candidate>();
        for (int i = 0; i < order.size() && chosen.size() < finalK; i++) {
            int index = order.get(i).index;
            if (index < 0 || index >= capped.size()) {
                continue;
            }
            Candidate c = capped.get(index);
            if (c.admitted() && !chosen.contains(c)) {
                c.rerankScore = order.get(i).score;
                chosen.add(c);
            }
        }
        // Rerank returned too little (duplicates/non-admitted): top up in incoming order
        // rather than answering from a thinner context than vector search already had.
        for (int i = 0; i < pool.size() && chosen.size() < finalK; i++) {
            Candidate c = pool.get(i);
            if (c.admitted() && !chosen.contains(c)) {
                chosen.add(c);
            }
        }
        return toPassages(chosen);
    }

    /** Final passages for this tier: Top3, except price/detail asks keep the configured TopK. */
    public static int rerankFinalK(String question, int topK) {
        if (looksLikePriceAsk(question) || OfferDetailAsk.isDetailAsk(question)) {
            return Math.max(SIMPLE_TOP_K, topK);
        }
        return SIMPLE_TOP_K;
    }

    /**
     * True only when rerank can plausibly change the answer: a pool wider than the final
     * set, and either a complex/multi-condition question or retrieval that is not
     * clearly confident (weak best cosine, or top hits too close to call).
     */
    public static boolean needsRerank(String question, double bestCosine, double secondCosine,
                               int poolSize, int finalK) {
        if (poolSize <= Math.max(1, finalK)) {
            return false;
        }
        if (isComplexQuestion(question)) {
            return true;
        }
        boolean confident = bestCosine >= RERANK_CONFIDENT_COSINE
                && bestCosine - secondCosine >= RERANK_CONFIDENT_MARGIN;
        return !confident;
    }

    /** Multi-condition / comparison / detail wording, reusing the existing classifiers. */
    public static boolean isComplexQuestion(String question) {
        if (question == null || question.trim().isEmpty()) {
            return false;
        }
        if (question.trim().length() > 240) {
            return true;
        }
        if (OfferDetailAsk.isDetailAsk(question) || FollowUpSearch.needsPlanner(question)) {
            return true;
        }
        String t = " " + question.toLowerCase(Locale.ROOT).trim() + " ";
        int questionMarks = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch == '?' || ch == '？') {
                questionMarks++;
            }
        }
        if (questionMarks > 1) {
            return true;
        }
        String[] markers = {
                " compare ", " comparison ", " versus ", " vs ", " difference ", " between ",
                " include ", " includes ", " included ", " including ", " what about ",
                " how about ", " and also ", " as well as ", " both ", " either ",
                " 比较 ", "对比", "区别", "包含", "包括", "还有", "以及", "同时", "哪个更", "还是",
                " banding ", " perbezaan ", " termasuk ", " dan juga "
        };
        for (int i = 0; i < markers.length; i++) {
            if (t.contains(markers[i])) {
                return true;
            }
        }
        return false;
    }

    private static List<RagPassage> toPassages(List<Candidate> chosen) {
        List<RagPassage> out = new ArrayList<RagPassage>();
        for (int i = 0; i < chosen.size(); i++) {
            Candidate c = chosen.get(i);
            if (c.content == null || c.content.isEmpty()) {
                continue;
            }
            RagPassage passage = new RagPassage();
            passage.setContent(c.content);
            passage.setTitle(c.title);
            passage.setSource(c.source);
            passage.setDocumentKey(c.documentKey);
            passage.setUploadedAt(c.uploadedAt);
            passage.setCosine(c.cosine);
            passage.setLexical(c.lexical);
            passage.setKeyword(c.keywordHit);
            passage.setNeighbor(c.graphHop);
            passage.setVersion(c.version);
            passage.setEffectiveAt(c.effectiveAt);
            passage.setSectionPath(c.sectionPath);
            passage.setSuperseded(c.superseded);
            passage.setChunkId(c.chunkId);
            passage.setScore(c.score);
            passage.setRerankScore(c.rerankScore);
            out.add(passage);
        }
        return out;
    }

    private List<Candidate> rankedCandidates(Long tenantId, Long branchId, float[] vector, String text) {
        List<Candidate> candidates = loadCandidates(tenantId, branchId, vector);
        if (appProperties.getRag().isHybrid() && !candidates.isEmpty()) {
            applyBm25(candidates, text);
        }
        Collections.sort(candidates, new Comparator<Candidate>() {
            @Override
            public int compare(Candidate o1, Candidate o2) {
                return Double.compare(o2.score, o1.score);
            }
        });
        return candidates;
    }

    private List<Candidate> takeTop(List<Candidate> candidates, int topK) {
        List<Candidate> out = new ArrayList<Candidate>();
        for (int i = 0; i < candidates.size() && out.size() < topK; i++) {
            if (candidates.get(i).admitted()) {
                out.add(candidates.get(i));
            }
        }
        return out;
    }

    /** Corrective trigger: nothing qualified, or even the best chunk is only a loose match. */
    private boolean shouldExpand(List<Candidate> primary) {
        AppProperties.Rag rag = appProperties.getRag();
        if (!rag.isMultiQuery() || appProperties.getMockAi().isEnabled() || rag.getMultiQueryVariants() < 1) {
            return false;
        }
        double best = 0.0d;
        for (int i = 0; i < primary.size(); i++) {
            if (primary.get(i).cosine > best) {
                best = primary.get(i).cosine;
            }
        }
        return best < rag.getMultiQueryWeakCosine();
    }

    /** Alternative wordings of the question. Empty when the rewrite fails, so retrieval stays as it was. */
    private List<String> rewriteQueries(String question) {
        int wanted = appProperties.getRag().getMultiQueryVariants();
        List<String> out = new ArrayList<String>();
        try {
            OpenAiClientService.LlmResult result = openAiClientService.chat(
                    "Rewrite the customer question into " + wanted + " short alternative search queries for a "
                            + "company knowledge base. Keep the same language as the question and cover different "
                            + "wording or likely synonyms. Output one query per line. No numbering, no explanation.",
                    question);
            if (result == null || result.isError() || result.getTokens() <= 0 || result.getContent() == null) {
                return out;
            }
            String[] lines = result.getContent().split("\\r?\\n");
            for (int i = 0; i < lines.length && out.size() < wanted; i++) {
                String line = lines[i].replaceFirst("^[\\s\\-*\\d.)]+", "").trim();
                if (line.isEmpty() || line.equalsIgnoreCase(question.trim()) || out.contains(line)) {
                    continue;
                }
                out.add(line);
            }
        } catch (RuntimeException ex) {
            return new ArrayList<String>();
        }
        return out;
    }

    /** Reciprocal Rank Fusion over the per-query ranked lists. Each chunk keeps its best cosine. */
    private List<Candidate> fuse(List<List<Candidate>> lists) {
        final double rrfK = 60.0d;
        final java.util.Map<String, double[]> fused = new java.util.LinkedHashMap<String, double[]>();
        for (int l = 0; l < lists.size(); l++) {
            List<Candidate> list = lists.get(l);
            for (int rank = 0; rank < list.size(); rank++) {
                Candidate c = list.get(rank);
                String key = c.content == null ? "" : c.content;
                double[] slot = fused.get(key);
                if (slot == null) {
                    slot = new double[] {0.0d, 0.0d, 0.0d, 0.0d};
                    fused.put(key, slot);
                }
                slot[0] += 1.0d / (rrfK + rank + 1);
                if (c.cosine > slot[1]) {
                    slot[1] = c.cosine;
                }
                if (c.keywordHit) {
                    slot[2] = 1.0d;
                }
                if (c.lexical > slot[3]) {
                    slot[3] = c.lexical;
                }
            }
        }
        List<java.util.Map.Entry<String, double[]>> entries =
                new ArrayList<java.util.Map.Entry<String, double[]>>(fused.entrySet());
        Collections.sort(entries, new Comparator<java.util.Map.Entry<String, double[]>>() {
            @Override
            public int compare(java.util.Map.Entry<String, double[]> a, java.util.Map.Entry<String, double[]> b) {
                return Double.compare(b.getValue()[0], a.getValue()[0]);
            }
        });
        List<Candidate> out = new ArrayList<Candidate>();
        for (int i = 0; i < entries.size(); i++) {
            double[] slot = entries.get(i).getValue();
            Candidate c = new Candidate(entries.get(i).getKey(), slot[1]);
            c.keywordHit = slot[2] > 0.0d;
            c.lexical = slot[3];
            c.score = slot[0];
            if (c.admitted()) {
                out.add(c);
            }
        }
        return out;
    }

    private List<Candidate> loadCandidates(Long tenantId, Long branchId, float[] vector) {
        if (pgVectorSql.hasChunkVectors(tenantId, vector)) {
            try {
                List<PgVectorSql.ChunkHit> hits = pgVectorSql.nearestChunks(tenantId, branchId, vector, HNSW_LIMIT);
                List<Candidate> candidates = new ArrayList<Candidate>();
                for (int i = 0; i < hits.size(); i++) {
                    PgVectorSql.ChunkHit hit = hits.get(i);
                    if (hit.getSimilarity() > MIN_COSINE) {
                        candidates.add(new Candidate(hit.getContent(), hit.getSimilarity()));
                    }
                }
                return candidates;
            } catch (DataAccessException ex) {
                return exactCandidates(tenantId, branchId, vector);
            }
        }
        return exactCandidates(tenantId, branchId, vector);
    }

    private List<Candidate> exactCandidates(Long tenantId, Long branchId, float[] vector) {
        List<Candidate> candidates = new ArrayList<Candidate>();
        for (KnowledgeChunk chunk : knowledgeChunkRepository.findByTenantId(tenantId)) {
            if (chunk.getSupersededAt() != null || !branchVisible(chunk.getBranchId(), branchId)) {
                continue;
            }
            double cosine = VectorUtils.cosineSimilarity(vector, VectorUtils.fromJson(chunk.getEmbeddingJson()));
            if (cosine > MIN_COSINE) {
                Candidate candidate = new Candidate(chunk.getContent(), cosine);
                candidate.chunkId = chunk.getId();
                candidates.add(candidate);
            }
        }
        return candidates;
    }

    private void applyBm25(List<Candidate> candidates, String question) {
        List<String> texts = new ArrayList<String>();
        for (int i = 0; i < candidates.size(); i++) {
            String content = candidates.get(i).content;
            texts.add(content == null ? "" : content);
        }
        double[] bm25 = Bm25.scores(texts, question);
        double maxBm25 = 0.0d;
        for (int i = 0; i < bm25.length; i++) {
            if (bm25[i] > maxBm25) {
                maxBm25 = bm25[i];
            }
        }
        for (int i = 0; i < candidates.size(); i++) {
            double normalized = maxBm25 == 0.0d ? 0.0d : bm25[i] / maxBm25;
            candidates.get(i).score = candidates.get(i).cosine + BM25_WEIGHT * normalized;
        }
    }

    private AskResult finishGreeting(Tenant tenant, String waUser, String question, String emotion,
                                     String locale, ChatbotAgent agent, boolean persist, ChatLog openTurn) {
        logRetrieve(tenant, false, 0, 0, false, "greet");
        // Deterministic template hello: pure greetings never call an LLM.
        // SemanticGreetingService has already rejected greeting+question
        // messages, so those still reach deterministic/RAG answers.
        String voice = agent == null ? (tenant == null ? null : tenant.getBrandVoice())
                : agent.getPersonality();
        String hello = localeService.greetingReply(question, locale,
                tenant == null ? null : tenant.getName(), voice);
        String traceJson = RetrievalTrace.build(null, "deterministic", "GREETING",
                tenant == null || tenant.getId() == null ? null : knowledgeVersion(tenant.getId()),
                null, -1.0d, "greeting");
        retrievalTrace.set(traceJson);
        if (persist) {
            persistAnswer(openTurn, tenant.getId(), waUser, question, hello, emotion, false, 0,
                    agent, "deterministic", "GREETING", false, ReplyIntent.GREETING, true, "greeting");
        }
        if (!persist) {
            retrievalTrace.remove();
            contextBudget.remove();
        }
        return new AskResult(hello, emotion, false, 0, false)
                .withMeta(ReplyIntent.GREETING, true, "greeting")
                .withTrace(traceJson, null);
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String buildSystemPrompt(Tenant tenant, String emotion, String locale, ChatbotAgent agent,
                                     boolean allowGeneralKnowledge, String question) {
        String bookingCta = localeService.msg("bot.booking.cta", locale);
        ChatbotAgent voice = agent == null ? companyAgent(tenant) : agent;
        String persona = voice == null ? tenant.getPersonaPrompt() : ChatbotAgentService.personaPrompt(voice);
        String languageLine = voice == null ? replyLanguageInstruction(tenant, locale) : agentLanguageInstruction(voice);
        boolean brief = briefTone(tenant, voice);
        String knowledgeLine;
        if (allowGeneralKnowledge) {
            knowledgeLine = brief
                    ? "Company notes are empty for this question. Answer in one or two short sentences from general knowledge "
                            + "of what the customer asked. Do not invent this company's prices, menu items, packages, "
                            + "promotions, or policies. Do not reply with only \"I'm not sure\"."
                    : "Company notes are empty for this question. Answer helpfully in 2-5 WhatsApp lines from general knowledge "
                            + "of what the customer asked. Do not invent this company's prices, menu items, packages, "
                            + "or policies. Do not reply with only \"I'm not sure\". After the helpful answer, offer to check with the team.";
        } else if (brief) {
            knowledgeLine = "Use CONTEXT only. Answer only what the customer asked. "
                    + "Do not add a promotion, package, or offer unless they asked about one. "
                    + "If CONTEXT does not answer the question, say you do not know, in the customer's language.";
        } else {
            knowledgeLine = "Use CONTEXT only. "
                    + "If CONTEXT does not answer the question, say you do not know, in the customer's language.";
        }
        String personality = voice == null ? tenant.getBrandVoice() : voice.getPersonality();
        return PromptBuilder.systemPrompt(
                companyVoiceService.role(tenant),
                companyVoiceService.industryGuard(),
                persona,
                emotion,
                companyVoiceService.tone(emotion),
                languageLine,
                knowledgeLine,
                tenant.getIndustryTemplate(),
                personality,
                brief,
                bookingCta,
                question);
    }

    private ChatbotAgent companyAgent(Tenant tenant) {
        if (tenant == null || tenant.getId() == null || chatbotAgentRepository == null) {
            return null;
        }
        List<ChatbotAgent> agents = chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId());
        return agents == null || agents.isEmpty() ? null : agents.get(0);
    }

    private boolean briefTone(Tenant tenant, ChatbotAgent agent) {
        if (agent != null && ChatbotAgentService.briefTone(agent.getPersonality())) {
            return true;
        }
        ChatbotAgent company = agent == null ? companyAgent(tenant) : agent;
        if (company != null && ChatbotAgentService.briefTone(company.getPersonality())) {
            return true;
        }
        String persona = tenant == null ? null : tenant.getPersonaPrompt();
        return persona != null && persona.toLowerCase().contains("short and simple");
    }

    /**
     * When this company's notes have no hit, still answer the question.
     * Prices and bookings stay on the notes, so a clinic and a restaurant do not invent a fee or a slot.
     */
    public static boolean allowsGeneralKnowledgeAnswer(String question) {
        if (question == null || question.trim().isEmpty()) {
            return false;
        }
        if (looksLikePriceAsk(question) || looksLikeBookingAsk(question)) {
            return false;
        }
        // What this business's offer/treatment includes is company fact, not
        // general knowledge — an empty KB must not invent product names.
        if (OfferDetailAsk.isDetailAsk(question)) {
            return false;
        }
        return true;
    }

    public static boolean looksLikeBookingAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT);
        return Keywords.any(t,
                "book", "booking", "appointment", "reserve", "reservation", "slot",
                "tempah", "预约", "預訂");
    }

    /** The agent's saved language, including Cantonese. */
    private String agentLanguageInstruction(ChatbotAgent agent) {
        String language = agent == null || agent.getLanguage() == null ? "" : agent.getLanguage().trim().toLowerCase();
        if ("yue".equals(language) || "cantonese".equals(language)) {
            return "Reply in Traditional Chinese using Cantonese wording.";
        }
        if (language.startsWith("zh")) {
            return "Reply in Simplified Chinese.";
        }
        if ("ms".equals(language) || language.startsWith("my") || language.startsWith("bm")) {
            return "Reply in Malay.";
        }
        if ("en".equals(language) || language.isEmpty()) {
            return "Reply in English.";
        }
        return "Reply in " + language + ".";
    }

    /** Reply language only. Retrieval stays cosine plus BM25 on the same embedding. */
    private String replyLanguageInstruction(Tenant tenant, String locale) {
        String voice = tenant.getBrandVoice() == null ? "" : tenant.getBrandVoice().trim().toLowerCase();
        if ("manglish".equals(voice)) {
            return "Reply in an informal Malay-English mix (Manglish).";
        }
        if ("yue".equals(voice) || "cantonese".equals(voice)) {
            return "Reply in Traditional Chinese using Cantonese wording.";
        }
        String code = locale == null ? "" : locale.toLowerCase();
        if (code.startsWith("zh")) {
            return "Reply in Simplified Chinese.";
        }
        if (code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm")) {
            return "Reply in Malay.";
        }
        return "Reply in English.";
    }

    /**
     * Pastes retrieved notes into the user prompt. Search still uses chunk text.
     * Each note carries the stored document title, and the source when the chunk has one.
     */
    public static String buildUserPrompt(List<RagPassage> passages, String question) {
        return PromptBuilder.userPrompt(passages, question);
    }

    /** Copies the stored document title and source onto candidates. Retrieval itself is unchanged. */
    private void attachStoredLabels(Long tenantId, Long branchId, List<Candidate> pool) {
        if (pool == null || pool.isEmpty()) {
            return;
        }
        List<String> texts = new ArrayList<String>();
        for (int i = 0; i < pool.size(); i++) {
            String content = pool.get(i).content;
            if (content != null && !content.isEmpty() && !texts.contains(content)) {
                texts.add(content);
            }
        }
        if (texts.isEmpty()) {
            return;
        }
        List<KnowledgeChunk> matched = knowledgeChunkRepository.findByTenantIdAndContentIn(tenantId, texts);
        java.util.Map<String, KnowledgeChunk> byContent = new java.util.LinkedHashMap<String, KnowledgeChunk>();
        for (int i = 0; i < matched.size(); i++) {
            KnowledgeChunk chunk = matched.get(i);
            if (!branchVisible(chunk.getBranchId(), branchId) || chunk.getContent() == null) {
                continue;
            }
            // Identical text in several versions: label it from the newest
            // current chunk, never from a superseded one.
            KnowledgeChunk current = byContent.get(chunk.getContent());
            if (current == null
                    || (current.getSupersededAt() != null && chunk.getSupersededAt() == null)
                    || (current.getSupersededAt() == null && chunk.getSupersededAt() == null
                    && KnowledgeConflictDetector.isNewer(
                    KnowledgeConflictDetector.ofChunk(chunk),
                    KnowledgeConflictDetector.ofChunk(current)))) {
                byContent.put(chunk.getContent(), chunk);
            }
        }
        for (int i = 0; i < pool.size(); i++) {
            Candidate candidate = pool.get(i);
            KnowledgeChunk chunk = byContent.get(candidate.content);
            if (chunk == null) {
                continue;
            }
            String documentTitle = chunk.getDocumentTitle() == null ? "" : chunk.getDocumentTitle().trim();
            if (!documentTitle.isEmpty()) {
                candidate.title = documentTitle;
            } else if (chunk.getTitle() != null && !chunk.getTitle().trim().isEmpty()) {
                candidate.title = chunk.getTitle().trim();
            }
            if (chunk.getSource() != null && !chunk.getSource().trim().isEmpty()) {
                candidate.source = chunk.getSource().trim();
            }
            candidate.documentKey = chunk.getDocumentKey();
            candidate.uploadedAt = chunk.getCreatedAt();
            candidate.version = chunk.getVersion();
            candidate.effectiveAt = chunk.getEffectiveAt();
            candidate.sectionPath = chunk.getSectionPath();
            candidate.superseded = chunk.getSupersededAt() != null;
            candidate.chunkId = chunk.getId();
        }
    }

    private void saveQaCache(Long tenantId, String question, String answer, float[] vector) {
        // One row per normalized question per tenant: refresh the existing
        // row (including a stale-version row) instead of accumulating
        // duplicates that crowd the HNSW nearest list.
        QaCacheEntry entry = null;
        for (QaCacheEntry existing : qaCacheEntryRepository.findByTenantId(tenantId)) {
            if (FaqCacheNormalizer.sameQuestion(question, existing.getQuestion())) {
                entry = existing;
                break;
            }
        }
        if (entry == null) {
            entry = new QaCacheEntry();
            entry.setTenantId(tenantId);
        }
        entry.setQuestion(question);
        entry.setAnswer(answer);
        entry.setEmbeddingJson(VectorUtils.toJson(vector));
        entry.setKnowledgeVersion(knowledgeVersion(tenantId));
        entry.setExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS));
        QaCacheEntry saved = qaCacheEntryRepository.saveAndFlush(entry);
        pgVectorSql.writeCacheEmbedding(saved.getId(), vector);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens) {
        saveLog(tenantId, waUser, q, a, emotion, cacheHit, tokens, null, "", "", false);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens,
                         ChatbotAgent agent, String model, String routeStage, boolean lowConfidence) {
        saveLog(tenantId, waUser, q, a, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence,
                null, false, null);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens,
                         ChatbotAgent agent, String model, String routeStage, boolean lowConfidence,
                         String intent, boolean deterministic, String outcome) {
        saveLog(tenantId, waUser, q, a, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence,
                intent, deterministic, outcome, null);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens,
                         ChatbotAgent agent, String model, String routeStage, boolean lowConfidence,
                         String intent, boolean deterministic, String outcome, String keySource) {
        ChatLog log = new ChatLog();
        log.setTenantId(tenantId);
        log.setWaUser(identityOrUnknown(waUser));
        log.setQuestion(q);
        log.setAnswer(a);
        log.setEmotion(emotion);
        log.setCacheHit(cacheHit);
        log.setTokensUsed(tokens);
        log.setLowConfidence(lowConfidence);
        applyRerankUsage(log);
        applyContextBudget(log);
        applyRetrievalTrace(log);
        applyMeta(log, intent, deterministic, outcome, cacheHit, tokens);
        if (model != null && !model.trim().isEmpty()) {
            String name = model.trim();
            log.setReplyModel(name.length() > 32 ? name.substring(0, 32) : name);
        }
        if (routeStage != null && !routeStage.trim().isEmpty()) {
            log.setRouteStage(routeStage.trim());
        }
        if (keySource != null && !keySource.trim().isEmpty()) {
            log.setKeySource(keySource.trim());
        }
        if (agent != null && agent.getId() != null) {
            log.setChatbotAgentId(agent.getId());
            if (agent.getName() != null && !agent.getName().trim().isEmpty()) {
                log.setChatbotAgentName(agent.getName().trim());
            }
        }
        chatLogRepository.save(log);
    }

    /**
     * Persist this turn's auxiliary rerank usage on the reply row. Consuming clears it,
     * and an empty consume never wipes usage already stored on the row.
     */
    private void applyRerankUsage(ChatLog row) {
        RerankService.TurnUsage usage = rerankService.consumeTurnUsage();
        if (usage == null || usage.calls <= 0) {
            return;
        }
        row.setRerankCalls(usage.calls);
        row.setRerankFailures(usage.failures);
        row.setRerankDocuments(usage.documents);
        row.setRerankEstimatedTokens((int) Math.min(Integer.MAX_VALUE, usage.estimatedTokens));
        row.setRerankLatencyMs((int) Math.min(Integer.MAX_VALUE, usage.latencyMs));
    }

    /** Persist this turn's staff retrieval trace; consuming clears it. */
    private void applyRetrievalTrace(ChatLog row) {
        String trace = retrievalTrace.get();
        retrievalTrace.remove();
        if (trace != null && !trace.isEmpty()) {
            row.setRetrievalTrace(trace);
        }
    }

    /** Persist this turn's context-budget record; consuming clears it. */
    private void applyContextBudget(ChatLog row) {
        String summary = contextBudget.get();
        contextBudget.remove();
        if (summary != null && !summary.isEmpty()) {
            row.setContextBudget(summary);
        }
    }

    /** Chat rows must always carry an identity; blank becomes a visible unknown bucket. */
    static String identityOrUnknown(String waUser) {
        return waUser == null || waUser.trim().isEmpty() ? "unknown:chat" : waUser.trim();
    }

    private void saveUnanswered(Long tenantId, String question) {
        Unanswered existing = unansweredRepository.findByTenantIdAndQuestionIgnoreCase(tenantId, question).orElse(null);
        if (existing == null) {
            Unanswered u = new Unanswered();
            u.setTenantId(tenantId);
            u.setQuestion(question);
            unansweredRepository.save(u);
        } else {
            existing.setHitCount(existing.getHitCount() + 1);
            existing.setLastAskedAt(Instant.now());
            unansweredRepository.save(existing);
        }
    }

    private static class CachedHit {
        private final QaCacheEntry entry;
        private final double score;
        private CachedHit(QaCacheEntry entry, double score) {
            this.entry = entry;
            this.score = score;
        }
    }

    private static class Candidate {
        private final String content;
        private final double cosine;
        private double score;
        /** BM25 score when this hit came from the keyword retriever. */
        private double lexical;
        /** Found by the keyword retriever. Admitted without the cosine gate. */
        private boolean keywordHit;
        /** Previous or next chunk of a retrieved passage in the same document. */
        private boolean graphHop;
        private String title;
        private String source;
        private String documentKey;
        private Instant uploadedAt;
        private Integer version;
        private Instant effectiveAt;
        private String sectionPath;
        private boolean superseded;
        private Long chunkId;
        private Double rerankScore;

        private Candidate(String content, double cosine) {
            this.content = content;
            this.cosine = cosine;
            this.score = cosine;
        }

        private boolean admitted() {
            return keywordHit || graphHop || cosine > MIN_COSINE;
        }
    }
}
