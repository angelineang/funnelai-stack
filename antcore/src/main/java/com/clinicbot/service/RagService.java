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

    ChatLog openTurn(Tenant tenant, String waUser, String question, String emotion);

    void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens);

    void closeTurn(ChatLog openTurn, String answer, String emotion, boolean cacheHit, int tokens,
                   ChatbotAgent agent, String model, String routeStage, boolean lowConfidence);

    String emotionOf(Tenant tenant, String question);

    void logOnly(Tenant tenant, String waUser, String question, String answer, String emotion);

    void ingest(Tenant tenant, String title, String content, String source);

    void ingest(Tenant tenant, String title, String content, String source, String documentKey, String documentTitle);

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
