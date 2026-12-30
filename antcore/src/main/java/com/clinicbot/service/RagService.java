package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Company knowledge answers. Callers depend on this contract.
 * {@link com.clinicbot.service.impl.RagServiceImpl} is the implementation.
 */
public interface RagService {

    AskResult ask(Tenant tenant, String waUser, String question);

    AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions, boolean allowCache);

    AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                  boolean allowCache, ChatbotAgent agent);

    AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                  boolean allowCache, ChatbotAgent agent, boolean introduce);

    AskResult ask(Tenant tenant, String waUser, String question, String extraInstructions,
                  boolean allowCache, ChatbotAgent agent, boolean introduce, ChatLog openTurn);

    AskResult greet(Tenant tenant, String waUser, String question, ChatLog openTurn);

    AskResult draft(Tenant tenant, String question, String extraInstructions, ChatbotAgent agent);

    /**
     * Stage C eval probe: ranked retrieval pool for a question (admitted
     * passages only, best first, at most {@code limit}), without generating
     * an answer or persisting anything. Used for Recall@k / nDCG; production
     * answers still trim this pool to the prompt TopK. Rerank is applied
     * when the production tier would rerank, extended to the probe limit so
     * Recall@20 measures the same ranking family customers get.
     */
    default List<RagPassage> retrieveRanked(Tenant tenant, String question, int limit) {
        return Collections.emptyList();
    }

    ChatLog openTurn(Tenant tenant, String waUser, String question, String emotion);

    void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens);

    void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                   ChatbotAgent agent, String model, String routeStage, boolean lowConfidence);

    /** Close a turn and record token-usage metadata (intent / deterministic / outcome). */
    void closeTurnMeta(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                       String intent, boolean deterministic, String outcome);

    String emotionOf(Tenant tenant, String question);

    void logOnly(Tenant tenant, String waUser, String question, String answer, String emotion);

    void ingest(Tenant tenant, String title, String content, String source);

    void ingest(Tenant tenant, String title, String content, String source, String documentKey, String documentTitle);

    /** Stores one chunk with Stage A governance metadata (hash, version, section, owner). */
    default void ingest(Tenant tenant, String title, String content, String source,
                        String documentKey, String documentTitle, KnowledgeChunkMeta meta) {
        ingest(tenant, title, content, source, documentKey, documentTitle);
    }

    class AskResult {
        private final String answer;
        private final String emotion;
        private final boolean cacheHit;
        private final int tokensUsed;
        private final boolean lowConfidence;
        private final String leadType;
        private final boolean handover;
        private final List<String> tags;
        private final boolean botPaused;
        /** 0..1 retrieval confidence; -1 when not scored (greetings, staff, fixed replies). */
        private final double confidence;
        private final String confidenceBand;
        private String intent;
        private boolean deterministic;
        private String outcome;
        /** Stage C staff trace JSON for this reply; null when not recorded. */
        private String retrievalTrace;
        /** Evidence passages that entered the prompt, in prompt order. */
        private List<RagPassage> evidence = Collections.emptyList();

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
            this.confidence = -1.0d;
            this.confidenceBand = null;
        }

        public AskResult(String answer, String emotion, boolean cacheHit, int tokensUsed, boolean lowConfidence,
                         double confidence, String confidenceBand) {
            this.answer = answer;
            this.emotion = emotion;
            this.cacheHit = cacheHit;
            this.tokensUsed = tokensUsed;
            this.lowConfidence = lowConfidence;
            this.leadType = null;
            this.handover = false;
            this.tags = Collections.emptyList();
            this.botPaused = false;
            this.confidence = confidence;
            this.confidenceBand = confidenceBand;
        }

        /** Copy with lead/handover context, keeping the confidence score. */
        public AskResult withLead(Lead lead) {
            AskResult base = fromLead(answer, emotion, cacheHit, tokensUsed, lowConfidence, lead, botPaused);
            return new AskResult(base.answer, base.emotion, base.cacheHit, base.tokensUsed, base.lowConfidence,
                    base.leadType, base.handover, base.tags, base.botPaused, confidence, confidenceBand)
                    .withMeta(intent, deterministic, outcome)
                    .withTrace(retrievalTrace, evidence);
        }

        public AskResult withLeadAndAnswer(Lead lead, String newAnswer) {
            AskResult base = fromLead(newAnswer, emotion, cacheHit, tokensUsed, lowConfidence, lead, botPaused);
            return new AskResult(base.answer, base.emotion, base.cacheHit, base.tokensUsed, base.lowConfidence,
                    base.leadType, base.handover, base.tags, base.botPaused, confidence, confidenceBand)
                    .withMeta(intent, deterministic, outcome)
                    .withTrace(retrievalTrace, evidence);
        }

        private AskResult(String answer, String emotion, boolean cacheHit, int tokensUsed, boolean lowConfidence,
                          String leadType, boolean handover, List<String> tags, boolean botPaused,
                          double confidence, String confidenceBand) {
            this.answer = answer;
            this.emotion = emotion;
            this.cacheHit = cacheHit;
            this.tokensUsed = tokensUsed;
            this.lowConfidence = lowConfidence;
            this.leadType = leadType;
            this.handover = handover;
            this.tags = tags == null ? Collections.<String>emptyList() : tags;
            this.botPaused = botPaused;
            this.confidence = confidence;
            this.confidenceBand = confidenceBand;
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
        public double getConfidence() { return confidence; }
        public String getConfidenceBand() { return confidenceBand; }
        public String getIntent() { return intent; }
        public boolean isDeterministic() { return deterministic; }
        public String getOutcome() { return outcome; }

        public AskResult withMeta(String intent, boolean deterministic, String outcome) {
            this.intent = intent;
            this.deterministic = deterministic;
            this.outcome = outcome;
            return this;
        }

        public String getRetrievalTrace() { return retrievalTrace; }
        public List<RagPassage> getEvidence() { return evidence; }

        public AskResult withTrace(String retrievalTrace, List<RagPassage> evidence) {
            this.retrievalTrace = retrievalTrace;
            this.evidence = evidence == null ? Collections.<RagPassage>emptyList() : evidence;
            return this;
        }
    }
}
