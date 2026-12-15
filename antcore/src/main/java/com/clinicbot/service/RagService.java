package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.*;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.repository.QaCacheEntryRepository;
import com.clinicbot.repository.UnansweredRepository;
import com.clinicbot.util.Bm25;
import com.clinicbot.util.Keywords;
import com.clinicbot.util.VectorUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class RagService {

    /** Same gate as before: a keyword-only chunk cannot enter the ask context. */
    private static final double MIN_COSINE = 0.05d;
    /** final = cosine + BM25_WEIGHT * (bm25 / maxBm25 in the cosine-qualified set). */
    private static final double BM25_WEIGHT = 0.25d;
    /** HNSW candidate pool. BM25 still re-ranks this set down to topK. */
    private static final int HNSW_LIMIT = 20;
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
    private final QaCacheEntryRepository qaCacheEntryRepository;
    private final ChatLogRepository chatLogRepository;
    private final UnansweredRepository unansweredRepository;
    private final AppProperties appProperties;
    private final PgVectorSql pgVectorSql;
    private final RerankService rerankService;

    public RagService(OpenAiClientService openAiClientService,
                      LlmChatService llmChatService,
                      EmotionService emotionService,
                      LocaleService localeService,
                      SemanticGreetingService semanticGreeting,
                      KnowledgeChunkRepository knowledgeChunkRepository,
                      QaCacheEntryRepository qaCacheEntryRepository,
                      ChatLogRepository chatLogRepository,
                      UnansweredRepository unansweredRepository,
                      AppProperties appProperties,
                      PgVectorSql pgVectorSql,
                      RerankService rerankService) {
        this.rerankService = rerankService;
        this.openAiClientService = openAiClientService;
        this.llmChatService = llmChatService;
        this.emotionService = emotionService;
        this.localeService = localeService;
        this.semanticGreeting = semanticGreeting;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.qaCacheEntryRepository = qaCacheEntryRepository;
        this.chatLogRepository = chatLogRepository;
        this.unansweredRepository = unansweredRepository;
        this.appProperties = appProperties;
        this.pgVectorSql = pgVectorSql;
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
        ChatLog log = new ChatLog();
        log.setTenantId(tenant.getId());
        log.setWaUser(waUser);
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
    public void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                          ChatbotAgent agent, String model, String routeStage, boolean lowConfidence) {
        if (openTurn == null || openTurn.getId() == null) {
            if (openTurn != null) {
                saveLog(openTurn.getTenantId(), openTurn.getWaUser(), openTurn.getQuestion(),
                        answer == null ? "" : answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence);
            }
            return;
        }
        ChatLog row = chatLogRepository.findById(openTurn.getId()).orElse(null);
        if (row == null) {
            saveLog(openTurn.getTenantId(), openTurn.getWaUser(), openTurn.getQuestion(),
                    answer == null ? "" : answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence);
            return;
        }
        row.setAnswer(answer == null ? "" : answer);
        if (emotion != null && !emotion.trim().isEmpty()) {
            row.setEmotion(emotion);
        }
        row.setCacheHit(cacheHit);
        row.setTokensUsed(tokens);
        row.setLowConfidence(lowConfidence);
        if (model != null && !model.trim().isEmpty()) {
            String name = model.trim();
            row.setReplyModel(name.length() > 32 ? name.substring(0, 32) : name);
        }
        if (routeStage != null && !routeStage.trim().isEmpty()) {
            row.setRouteStage(routeStage.trim());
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
        String emotion = emotionOf(tenant, question);
        // Semantic greetings skip knowledge retrieval — "Halo" alone is hello, not Halo laser.
        if (semanticGreeting.isGreeting(question)) {
            String locale = localeService.replyLocale(question, tenant == null ? null : tenant.getLocale());
            if (agent != null) {
                locale = ChatbotAgentService.agentLocale(agent, locale);
            }
            return finishGreeting(tenant, waUser, question, emotion, locale, agent, persist, openTurn);
        }
        float[] vector = openAiClientService.embed(question);
        boolean followUp = FollowUpSearch.needsPlanner(question);
        boolean useCache = persist && allowCache && agent == null && !followUp;

        CachedHit cacheHit = useCache ? findCacheHit(tenant.getId(), vector) : null;
        if (cacheHit != null) {
            cacheHit.entry.setHitCount(cacheHit.entry.getHitCount() + 1);
            qaCacheEntryRepository.save(cacheHit.entry);
            persistAnswer(openTurn, tenant.getId(), waUser, question, cacheHit.entry.getAnswer(), emotion,
                    true, 0, null, "", "", false);
            return new AskResult(cacheHit.entry.getAnswer(), emotion, true, 0, false);
        }

        List<String> chunks = topChunks(tenant.getId(), vector, question);
        // "I have dark spot" does not share words with "pigmentation / sun spots" in the menu.
        String concernQuery = concernSearchQuery(question);
        if (!concernQuery.isEmpty()) {
            chunks = mergeChunkLists(chunks, topChunks(tenant.getId(), openAiClientService.embed(concernQuery), concernQuery));
        }
        // Vague "how much / price for all" often misses the Price line — pull menu fee chunks too.
        if (FollowUpSearch.needsPlanner(question) && looksLikePriceAsk(question) && !chunksMentionPrice(chunks)) {
            String feeQuery = question + " First Trial price RM";
            chunks = mergeChunkLists(chunks, topChunks(tenant.getId(), openAiClientService.embed(feeQuery), feeQuery));
        }
        int plannedTokens = 0;
        if (followUp) {
            FollowUpResult followed = followUpSearches(tenant, question, extraInstructions, chunks);
            chunks = followed.chunks;
            plannedTokens = followed.tokens;
        }
        String detected = localeService.replyLocale(question, tenant.getLocale());
        String locale = agent == null ? detected : ChatbotAgentService.agentLocale(agent, detected);
        boolean emptyKb = chunks == null || chunks.isEmpty();
        // "What is X" / treatment differences: allow general LLM knowledge when the clinic KB has no hit.
        boolean allowGeneral = emptyKb && allowsGeneralKnowledgeAnswer(question);
        String system = buildSystemPrompt(tenant, emotion, locale, agent, allowGeneral);
        if (followUp && !allowGeneral) {
            system = system + "\nFor a suggestion or comparison, use only treatments and prices that appear in CONTEXT. "
                    + "If a price is missing, say it is not in the menu. Do not invent a price.";
        }
        if (extraInstructions != null && !extraInstructions.isEmpty()) {
            system = system + "\n" + extraInstructions;
        }
        String userPrompt = buildUserPrompt(chunks, question);
        String pinned = agent == null ? "" : agent.getLlmProvider();
        OpenAiClientService.LlmResult llm = llmChatService.chatRouted(tenant, system, userPrompt, pinned, question, vector);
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
        // Empty KB + allowed general answer is not "low confidence" — do not append bot.fallback.
        boolean lowConfidence = llm.isError() || (emptyKb && !allowGeneral);
        if (persist) {
            if (emptyKb) {
                saveUnanswered(tenant.getId(), question);
            } else if (useCache && !llm.isError()) {
                saveQaCache(tenant.getId(), question, llm.getContent(), vector);
            }
            // A failed call is not the model's answer, so it gets no rule and cannot be scored.
            persistAnswer(openTurn, tenant.getId(), waUser, question, spoken, emotion, false,
                    llm.getTokens() + plannedTokens, agent,
                    llm.getProvider(), llm.isError() ? "" : llm.getRouteStage(), lowConfidence);
        }
        return new AskResult(spoken, emotion, false, llm.getTokens() + plannedTokens, lowConfidence);
    }

    private void persistAnswer(ChatLog openTurn, Long tenantId, String waUser, String question, String answer,
                               String emotion, boolean cacheHit, int tokens, ChatbotAgent agent,
                               String model, String routeStage, boolean lowConfidence) {
        if (openTurn != null && openTurn.getId() != null) {
            closeTurn(openTurn, answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence);
            return;
        }
        saveLog(tenantId, waUser, question, answer, emotion, cacheHit, tokens, agent, model, routeStage, lowConfidence);
    }

    /**
     * After the first chunks are known, ask for at most two more menu searches.
     * A failed plan keeps the first chunks.
     */
    private FollowUpResult followUpSearches(Tenant tenant, String question, String extra, List<String> chunks) {
        if (appProperties.getMockAi().isEnabled()) {
            return new FollowUpResult(chunks, 0);
        }
        OpenAiClientService.LlmResult plan;
        try {
            plan = openAiClientService.chat(
                    "You plan at most 2 company-menu searches. The first search already ran. "
                            + "If those chunks already name the treatments and their prices, output NONE. "
                            + "If a suggestion or comparison still lacks a treatment or its price, output one short "
                            + "search query per line, at most 2. Use a treatment name from the question or the chunks, "
                            + "plus the word price when the price is missing. Do not invent a treatment that neither "
                            + "the question nor the chunks mention. No numbering.",
                    followUpRequest(question, extra, chunks));
        } catch (RuntimeException ex) {
            return new FollowUpResult(chunks, 0);
        }
        if (plan == null || plan.isError() || plan.getTokens() <= 0) {
            return new FollowUpResult(chunks, 0);
        }
        List<String> queries = FollowUpSearch.queries(plan.getContent(), question);
        List<String> merged = new ArrayList<String>();
        if (chunks != null) {
            merged.addAll(chunks);
        }
        for (int i = 0; i < queries.size(); i++) {
            String query = queries.get(i);
            List<String> more = topChunks(tenant.getId(), openAiClientService.embed(query), query);
            for (int n = 0; n < more.size() && merged.size() < 8; n++) {
                String content = more.get(n);
                if (content != null && !content.isEmpty() && !merged.contains(content)) {
                    merged.add(content);
                }
            }
        }
        return new FollowUpResult(merged, plan.getTokens());
    }

    static boolean looksLikePriceAsk(String question) {
        if (question == null) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT);
        return t.contains("price") || t.contains("harga") || t.contains("berapa") || t.contains("how much")
                || t.contains("cost") || t.contains("rm") || t.contains("多少钱") || t.contains("几多钱");
    }

    static boolean chunksMentionPrice(List<String> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return false;
        }
        for (int i = 0; i < chunks.size(); i++) {
            String c = chunks.get(i) == null ? "" : chunks.get(i).toLowerCase(Locale.ROOT);
            if (c.contains("rm") || c.contains("price") || trialWord(c) || c.contains("harga") || c.contains("from rm")) {
                return true;
            }
        }
        return false;
    }

    private static boolean trialWord(String lowerChunk) {
        return lowerChunk.contains("first trial") || lowerChunk.contains("trial from");
    }

    private static List<String> mergeChunkLists(List<String> primary, List<String> extra) {
        List<String> merged = new ArrayList<String>();
        if (primary != null) {
            merged.addAll(primary);
        }
        if (extra != null) {
            for (int i = 0; i < extra.size(); i++) {
                String content = extra.get(i);
                if (content != null && !content.isEmpty() && !merged.contains(content)) {
                    merged.add(content);
                }
            }
        }
        return merged;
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
        private final List<String> chunks;
        private final int tokens;

        private FollowUpResult(List<String> chunks, int tokens) {
            this.chunks = chunks;
            this.tokens = tokens;
        }
    }

    public String emotionOf(Tenant tenant, String question) {
        return tenant.isEmotionEnabled() ? emotionService.classify(question) : "neutral";
    }

    /** Stores a message the bot did not answer with RAG, such as a handover. */
    @Transactional
    public void logOnly(Tenant tenant, String waUser, String question, String answer, String emotion) {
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
        chunk.setEmbeddingJson(VectorUtils.toJson(vector));
        KnowledgeChunk saved = knowledgeChunkRepository.saveAndFlush(chunk);
        pgVectorSql.writeChunkEmbedding(saved.getId(), vector);
    }

    private CachedHit findCacheHit(Long tenantId, float[] vector) {
        if (pgVectorSql.hasCacheVectors(tenantId, vector)) {
            try {
                return findCacheHitHnsw(tenantId, vector);
            } catch (DataAccessException ex) {
                return findCacheHitExact(tenantId, vector);
            }
        }
        return findCacheHitExact(tenantId, vector);
    }

    /**
     * Nearest qa_cache row by cosine distance. Hit only when similarity is at least
     * cache-min-score and the row is not expired. BM25 is not mixed in.
     */
    private CachedHit findCacheHitHnsw(Long tenantId, float[] vector) {
        double min = appProperties.getRag().getCacheMinScore();
        List<PgVectorSql.CacheHit> hits = pgVectorSql.nearestCache(tenantId, vector, HNSW_LIMIT);
        for (int i = 0; i < hits.size(); i++) {
            PgVectorSql.CacheHit hit = hits.get(i);
            QaCacheEntry entry = qaCacheEntryRepository.findById(hit.getId()).orElse(null);
            if (entry == null) {
                continue;
            }
            if (entry.getExpiresAt() != null && entry.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            if (hit.getSimilarity() >= min) {
                return new CachedHit(entry, hit.getSimilarity());
            }
            return null;
        }
        return null;
    }

    private CachedHit findCacheHitExact(Long tenantId, float[] vector) {
        double min = appProperties.getRag().getCacheMinScore();
        QaCacheEntry best = null;
        double bestScore = -1.0d;
        for (QaCacheEntry entry : qaCacheEntryRepository.findByTenantId(tenantId)) {
            if (entry.getExpiresAt() != null && entry.getExpiresAt().isBefore(Instant.now())) {
                continue;
            }
            double score = VectorUtils.cosineSimilarity(vector, VectorUtils.fromJson(entry.getEmbeddingJson()));
            if (score > bestScore) {
                bestScore = score;
                best = entry;
            }
        }
        if (best != null && bestScore >= min) {
            return new CachedHit(best, bestScore);
        }
        return null;
    }

    /**
     * HNSW nearest 20 for this tenant, then the existing gate and BM25 re-rank.
     * Falls back to exact cosine over embedding JSON when no vector rows exist.
     */
    private List<String> topChunks(Long tenantId, float[] vector, String question) {
        int topK = appProperties.getRag().getTopK();
        List<Candidate> primary = rankedCandidates(tenantId, vector, question);
        List<List<Candidate>> lists = new ArrayList<List<Candidate>>();
        lists.add(primary);
        List<Candidate> keyword = keywordCandidates(tenantId, question);
        if (!keyword.isEmpty()) {
            lists.add(keyword);
        }
        if (shouldExpand(primary)) {
            List<String> variants = rewriteQueries(question);
            for (int i = 0; i < variants.size(); i++) {
                String variant = variants.get(i);
                lists.add(rankedCandidates(tenantId, openAiClientService.embed(variant), variant));
            }
        }
        List<Candidate> pool = lists.size() > 1 ? fuse(lists) : primary;
        pool = expandGraph(tenantId, pool);
        return rerankTop(question, pool, topK);
    }

    /**
     * Independent keyword retriever over the whole company, not only the vector candidates.
     * A hit needs real evidence: the best BM25 score must clear a floor, and only hits near the
     * best score are kept. Hits skip the cosine gate on purpose, so a code or exact name that
     * vector search missed can still reach the answer.
     */
    private List<Candidate> keywordCandidates(Long tenantId, String question) {
        List<Candidate> out = new ArrayList<Candidate>();
        if (!appProperties.getRag().isKeywordRetrieval()) {
            return out;
        }
        final List<String> contents = knowledgeChunkRepository.findContentsByTenantId(tenantId);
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
            c.score = scores[index];
            out.add(c);
        }
        return out;
    }

    /** One hop to the previous and next chunk of the same uploaded document. */
    private List<Candidate> expandGraph(Long tenantId, List<Candidate> pool) {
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
                if (neighbor == null || neighbor.getContent() == null || !seen.add(neighbor.getContent())) {
                    continue;
                }
                Candidate extra = new Candidate(neighbor.getContent(), 0.0d);
                extra.graphHop = true;
                extra.score = seed.score;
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

    /** Cross-encoder pass over the whole candidate pool. Any failure keeps the incoming order. */
    private List<String> rerankTop(String question, List<Candidate> pool, int topK) {
        if (pool.size() > 1 && !appProperties.getMockAi().isEnabled() && rerankService.enabled()) {
            List<String> texts = new ArrayList<String>();
            for (int i = 0; i < pool.size(); i++) {
                texts.add(pool.get(i).content == null ? "" : pool.get(i).content);
            }
            List<Integer> order = rerankService.rank(question, texts, topK);
            if (order != null) {
                List<String> out = new ArrayList<String>();
                for (int i = 0; i < order.size() && out.size() < topK; i++) {
                    Candidate c = pool.get(order.get(i).intValue());
                    if (c.admitted()) {
                        out.add(c.content);
                    }
                }
                return out;
            }
        }
        return takeTop(pool, topK);
    }

    private List<Candidate> rankedCandidates(Long tenantId, float[] vector, String text) {
        List<Candidate> candidates = loadCandidates(tenantId, vector);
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

    private List<String> takeTop(List<Candidate> candidates, int topK) {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < candidates.size() && i < topK; i++) {
            if (candidates.get(i).admitted()) {
                out.add(candidates.get(i).content);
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
                    slot = new double[] {0.0d, 0.0d, 0.0d};
                    fused.put(key, slot);
                }
                slot[0] += 1.0d / (rrfK + rank + 1);
                if (c.cosine > slot[1]) {
                    slot[1] = c.cosine;
                }
                if (c.keywordHit) {
                    slot[2] = 1.0d;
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
            c.score = slot[0];
            if (c.admitted()) {
                out.add(c);
            }
        }
        return out;
    }

    private List<Candidate> loadCandidates(Long tenantId, float[] vector) {
        if (pgVectorSql.hasChunkVectors(tenantId, vector)) {
            try {
                List<PgVectorSql.ChunkHit> hits = pgVectorSql.nearestChunks(tenantId, vector, HNSW_LIMIT);
                List<Candidate> candidates = new ArrayList<Candidate>();
                for (int i = 0; i < hits.size(); i++) {
                    PgVectorSql.ChunkHit hit = hits.get(i);
                    if (hit.getSimilarity() > MIN_COSINE) {
                        candidates.add(new Candidate(hit.getContent(), hit.getSimilarity()));
                    }
                }
                return candidates;
            } catch (DataAccessException ex) {
                return exactCandidates(tenantId, vector);
            }
        }
        return exactCandidates(tenantId, vector);
    }

    private List<Candidate> exactCandidates(Long tenantId, float[] vector) {
        List<Candidate> candidates = new ArrayList<Candidate>();
        for (KnowledgeChunk chunk : knowledgeChunkRepository.findByTenantId(tenantId)) {
            double cosine = VectorUtils.cosineSimilarity(vector, VectorUtils.fromJson(chunk.getEmbeddingJson()));
            if (cosine > MIN_COSINE) {
                candidates.add(new Candidate(chunk.getContent(), cosine));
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
        OpenAiClientService.LlmResult greet = warmGreetingLlm(tenant, question, emotion, locale, agent);
        String hello;
        int tokens;
        // Always tag greetings so Conversation thumbs work (scorable = replyModel + routeStage).
        String model = "openai";
        String routeStage = "GENERAL";
        if (greet != null && !blank(greet.getContent())) {
            hello = greet.getContent().trim();
            tokens = greet.getTokens();
            if (!blank(greet.getProvider())) {
                model = greet.getProvider();
            }
            if (!blank(greet.getRouteStage())) {
                routeStage = greet.getRouteStage();
            }
        } else {
            hello = localeService.greetingReply(question, locale);
            tokens = 0;
        }
        if (persist) {
            persistAnswer(openTurn, tenant.getId(), waUser, question, hello, emotion, false, tokens,
                    agent, model, routeStage, false);
        }
        return new AskResult(hello, emotion, false, tokens, false);
    }

    /**
     * Fresh LLM hello only — no knowledge retrieval, no QA cache, no saved greeting template.
     * Null / empty content means the caller may use a last-resort i18n line.
     */
    private OpenAiClientService.LlmResult warmGreetingLlm(Tenant tenant, String question, String emotion,
                                                          String locale, ChatbotAgent agent) {
        if (tenant == null) {
            return null;
        }
        String clinic = tenant.getName() == null || tenant.getName().trim().isEmpty()
                ? "our clinic" : tenant.getName().trim();
        String languageLine = agent == null ? replyLanguageInstruction(tenant, locale) : agentLanguageInstruction(agent);
        String emotionLabel = emotion == null ? "neutral" : emotion;
        String system = "You are the WhatsApp receptionist for " + clinic + "."
                + "\n" + languageLine
                + "\nEmotion=" + emotionLabel
                + "\nTone: very warm, friendly, and welcoming — like a kind front-desk host who is genuinely glad they messaged."
                + " Sound human and soft. A light smile in the wording is good; do not be stiff, corporate, or cold."
                + "\nThe customer only sent a greeting. Write a short, very warm WhatsApp hello (1-2 lines)."
                + " Open with a cheerful hello that matches their language, then one gentle invite to share what they need."
                + " Invent fresh wording every time — never reuse a fixed template, saved greeting, or canned FAQ line."
                + " Do not look up or quote knowledge-base text. Do not name treatments, lasers, products, or prices."
                + " Do not ask for name, phone, IC, occupation, location, or booking details."
                + " If the greeting word is also a treatment name (for example Halo), still treat it only as hello."
                + " Never reply with low-confidence or \"I'm not sure\" fallback copy — this is only a warm hello.";
        try {
            // Cheap creative model first so greetings are not answered from QA cache / canned copy.
            OpenAiClientService.LlmResult result = openAiClientService.chatCreative(system, question);
            if (result != null && !result.isError() && !blank(result.getContent())) {
                return result;
            }
            result = llmChatService.chat(tenant, system, question);
            if (result == null || result.isError() || blank(result.getContent())) {
                return null;
            }
            if (blank(result.getProvider()) || blank(result.getRouteStage())) {
                String engine = blank(result.getProvider()) ? "openai" : result.getProvider();
                String stage = blank(result.getRouteStage()) ? "GENERAL" : result.getRouteStage();
                return result.withRoute(engine, stage);
            }
            return result;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String buildSystemPrompt(Tenant tenant, String emotion, String locale, ChatbotAgent agent) {
        return buildSystemPrompt(tenant, emotion, locale, agent, false);
    }

    private String buildSystemPrompt(Tenant tenant, String emotion, String locale, ChatbotAgent agent,
                                     boolean allowGeneralKnowledge) {
        String bookingCta = localeService.msg("bot.booking.cta", locale);
        String persona = agent == null ? tenant.getPersonaPrompt() : ChatbotAgentService.personaPrompt(agent);
        String languageLine = agent == null ? replyLanguageInstruction(tenant, locale) : agentLanguageInstruction(agent);
        String knowledgeLine = allowGeneralKnowledge
                ? "Clinic CONTEXT is empty for this question. Answer helpfully from general treatment/product knowledge "
                        + "in 2-5 WhatsApp lines. Name what kind of treatment usually helps this concern. "
                        + "Do not invent this clinic's prices, discounts, packages, or promotions. "
                        + "Do not diagnose or prescribe. Do not reply with only \"I'm not sure\". "
                        + "Offer a consultation with the clinic team after the helpful answer."
                : "Use CONTEXT only. Keep 2-5 WhatsApp lines.";
        String prompt = persona
                + "\nEmotion=" + emotion
                + toneInstruction(emotion)
                + "\n" + languageLine
                + "\n" + knowledgeLine;
        if (!"angry".equals(emotion)) {
            prompt = prompt + "\nIf suitable, gently include: " + bookingCta;
        }
        return prompt;
    }

    /**
     * When the knowledge base has no hit, still let the LLM explain "what is X" / how treatments
     * differ — not prices, booking slots, or clinic-specific packages.
     */
    static boolean allowsGeneralKnowledgeAnswer(String question) {
        if (question == null || question.trim().isEmpty()) {
            return false;
        }
        if (looksLikePriceAsk(question)) {
            return false;
        }
        if (isSkinConcern(question)) {
            return true;
        }
        return SemanticHandoverService.looksLikeTreatmentInfoQuestion(question);
    }

    /**
     * Extra menu search for a skin concern whose words are not the menu's words.
     * Empty for prices, so a price question cannot pull a general treatment page and invent a fee.
     */
    static String concernSearchQuery(String question) {
        if (question == null || looksLikePriceAsk(question) || !isSkinConcern(question)) {
            return "";
        }
        String t = question.toLowerCase(Locale.ROOT);
        if (Keywords.any(t,
                "dark spot", "dark spots", "sun spot", "sun spots", "pigment", "pigmentation",
                "melasma", "freckle", "freckles", "jeragat", "tompok", "黑斑", "色斑")) {
            return "pigmentation sun spots freckles brightening laser";
        }
        if (Keywords.any(t, "acne", "pimple", "pimples", "breakout", "jerawat", "痘")) {
            return "acne laser acne marks chemical peel";
        }
        return "skin treatment consultation";
    }

    static boolean isSkinConcern(String question) {
        if (question == null || question.trim().isEmpty()) {
            return false;
        }
        String t = question.toLowerCase(Locale.ROOT);
        return Keywords.any(t,
                "dark spot", "dark spots", "sun spot", "sun spots", "pigment", "pigmentation",
                "melasma", "freckle", "freckles", "jeragat", "tompok", "uneven skin",
                "acne", "pimple", "pimples", "breakout", "scar", "scars", "pore", "pores",
                "dull", "wrinkle", "wrinkles", "redness", "rosacea", "jerawat",
                "黑斑", "色斑", "暗沉", "痘");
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
     * Tone only. Retrieval is unchanged.
     * Excited → match energy and invite next step.
     * Neutral / disinterested → warm soft push (gentle CTA, no hard sell).
     * Anxious → calm. Angry before frustrated in EmotionService.
     */
    static String toneInstruction(String emotion) {
        String e = emotion == null ? "neutral" : emotion.trim().toLowerCase();
        if ("angry".equals(e)) {
            return "\nTone: short and calm. Apologize once. No sales pitch and no extra treatment suggestion. "
                    + "Ask one question so the clinic can follow up. Do not promise a medical result.";
        }
        if ("frustrated".equals(e)) {
            return "\nTone: be patient. Offer one option. Acknowledge the wait or the repeat problem. "
                    + "Do not invent a price.";
        }
        if ("sad".equals(e) || "insecure".equals(e)) {
            return "\nTone: very warm, sweet, and comforting. Acknowledge their feelings first with kindness. "
                    + "Give gentle confidence that the clinic can help look after their skin. "
                    + "Do not dismiss them, joke, or sound clinical. Soften worry; do not diagnose. "
                    + "Keep 2-4 short WhatsApp lines and invite one gentle next step.";
        }
        if ("anxious".equals(e)) {
            return "\nTone: calm, warm, and reassuring. Soften worry about skin, pain, side effects, or safety. "
                    + "Do not scare them. Keep it short and invite one gentle question.";
        }
        if ("excited".equals(e)) {
            return "\nTone: match their excitement — upbeat, encouraging, and clear. "
                    + "Affirm they are on a good track. Offer one easy next step (book, consult, or send options). "
                    + "Do not invent a price or oversell; keep 2-4 short WhatsApp lines.";
        }
        if ("disinterested".equals(e) || "neutral".equals(e)) {
            return "\nTone: warm and friendly soft push. Keep it light — no hard sell. "
                    + "Share one helpful benefit or popular option from CONTEXT, then invite a low-friction next step "
                    + "(e.g. ask what concern they want to improve, or offer a consult/booking). "
                    + "Quote prices from CONTEXT only when asked; do not invent a price or discount.";
        }
        // price_sensitive, confused, and other everyday emotions — warm receptionist voice.
        return "\nTone: warm and friendly. Sound welcoming. Quote prices from CONTEXT only when asked; "
                + "do not invent a price or discount.";
    }

    private String buildUserPrompt(List<String> chunks, String question) {
        StringBuilder sb = new StringBuilder();
        sb.append("CONTEXT:\n");
        if (chunks.isEmpty()) {
            sb.append("(empty)\n");
        } else {
            for (String c : chunks) {
                sb.append("- ").append(c).append("\n");
            }
        }
        sb.append("\nUser: ").append(question);
        return sb.toString();
    }

    private void saveQaCache(Long tenantId, String question, String answer, float[] vector) {
        QaCacheEntry entry = new QaCacheEntry();
        entry.setTenantId(tenantId);
        entry.setQuestion(question);
        entry.setAnswer(answer);
        entry.setEmbeddingJson(VectorUtils.toJson(vector));
        entry.setExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS));
        QaCacheEntry saved = qaCacheEntryRepository.saveAndFlush(entry);
        pgVectorSql.writeCacheEmbedding(saved.getId(), vector);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens) {
        saveLog(tenantId, waUser, q, a, emotion, cacheHit, tokens, null, "", "", false);
    }

    private void saveLog(Long tenantId, String waUser, String q, String a, String emotion, boolean cacheHit, int tokens,
                         ChatbotAgent agent, String model, String routeStage, boolean lowConfidence) {
        ChatLog log = new ChatLog();
        log.setTenantId(tenantId);
        log.setWaUser(waUser);
        log.setQuestion(q);
        log.setAnswer(a);
        log.setEmotion(emotion);
        log.setCacheHit(cacheHit);
        log.setTokensUsed(tokens);
        log.setLowConfidence(lowConfidence);
        if (model != null && !model.trim().isEmpty()) {
            String name = model.trim();
            log.setReplyModel(name.length() > 32 ? name.substring(0, 32) : name);
        }
        if (routeStage != null && !routeStage.trim().isEmpty()) {
            log.setRouteStage(routeStage.trim());
        }
        if (agent != null && agent.getId() != null) {
            log.setChatbotAgentId(agent.getId());
            if (agent.getName() != null && !agent.getName().trim().isEmpty()) {
                log.setChatbotAgentName(agent.getName().trim());
            }
        }
        chatLogRepository.save(log);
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
        /** Found by the keyword retriever. Admitted without the cosine gate. */
        private boolean keywordHit;
        /** Previous or next chunk of a retrieved passage in the same document. */
        private boolean graphHop;

        private Candidate(String content, double cosine) {
            this.content = content;
            this.cosine = cosine;
            this.score = cosine;
        }

        private boolean admitted() {
            return keywordHit || graphHop || cosine > MIN_COSINE;
        }
    }

    public static class AskResult {
        private final String answer;
        private final String emotion;
        private final boolean cacheHit;
        private final int tokensUsed;
        private final boolean lowConfidence;
        private final String leadType;
        private final boolean handover;
        private final List<String> tags;
        private final boolean botPaused;

        public AskResult(String answer, String emotion, boolean cacheHit, int tokensUsed, boolean lowConfidence) {
            this(answer, emotion, cacheHit, tokensUsed, lowConfidence, null, false, Collections.<String>emptyList(), false);
        }

        public AskResult(String answer, String emotion, boolean cacheHit, int tokensUsed, boolean lowConfidence,
                         String leadType, boolean handover, List<String> tags, boolean botPaused) {
            this.answer = answer;
            this.emotion = emotion;
            this.cacheHit = cacheHit;
            this.tokensUsed = tokensUsed;
            this.lowConfidence = lowConfidence;
            this.leadType = leadType;
            this.handover = handover;
            this.tags = tags == null ? Collections.<String>emptyList() : tags;
            this.botPaused = botPaused;
        }

        public static AskResult paused(String answer, String emotion, Lead lead) {
            return fromLead(answer, emotion, false, 0, false, lead, true);
        }

        public static AskResult fromLead(String answer, String emotion, boolean cacheHit, int tokensUsed,
                                         boolean lowConfidence, Lead lead) {
            return fromLead(answer, emotion, cacheHit, tokensUsed, lowConfidence, lead, false);
        }

        private static AskResult fromLead(String answer, String emotion, boolean cacheHit, int tokensUsed,
                                          boolean lowConfidence, Lead lead, boolean botPaused) {
            String type = lead != null && lead.getLeadType() != null ? lead.getLeadType().name() : null;
            boolean hand = lead != null && lead.isHandover();
            List<String> tagList = tagsOf(lead);
            return new AskResult(answer, emotion, cacheHit, tokensUsed, lowConfidence, type, hand, tagList, botPaused);
        }

        private static List<String> tagsOf(Lead lead) {
            if (lead == null || lead.getCrmTags() == null || lead.getCrmTags().trim().isEmpty()) {
                return Collections.emptyList();
            }
            List<String> out = new ArrayList<String>();
            for (String part : lead.getCrmTags().split(",")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
            return out;
        }

        public String getAnswer() { return answer; }
        public String getEmotion() { return emotion; }
        public boolean isCacheHit() { return cacheHit; }
        public int getTokensUsed() { return tokensUsed; }
        public boolean isLowConfidence() { return lowConfidence; }
        public String getLeadType() { return leadType; }
        public boolean isHandover() { return handover; }
        public List<String> getTags() { return tags; }
        public boolean isBotPaused() { return botPaused; }
    }
}
