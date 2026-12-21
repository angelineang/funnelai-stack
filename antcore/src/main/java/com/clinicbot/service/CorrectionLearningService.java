package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.Unanswered;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.KnowledgeSuggestionRepository;
import com.clinicbot.repository.UnansweredRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Learn-from-corrections loop.
 *
 * <p>When a human replies in a conversation the bot was handling (or after a
 * low-confidence bot answer), the customer question + human answer pair is
 * captured as a {@link KnowledgeSuggestion}, clustered with similar questions
 * for that tenant. Unanswered questions are surfaced the same way. Nothing is
 * added to the knowledge base until the owner approves a suggestion, at which
 * point the Q&amp;A is ingested as tenant knowledge.
 */
@Service
public class CorrectionLearningService {

    private static final Logger log = LoggerFactory.getLogger(CorrectionLearningService.class);

    private static final Set<String> STOPWORDS = new HashSet<String>(Arrays.asList(
            "the", "a", "an", "is", "are", "do", "does", "can", "i", "you", "we", "to", "for",
            "of", "and", "or", "what", "how", "much", "many", "when", "where", "please",
            "have", "has", "available", "there", "got", "your", "our", "ada", "tak", "ke", "yang", "dan", "untuk", "berapa", "bila", "mana", "boleh"));

    private final KnowledgeSuggestionRepository suggestionRepository;
    private final ChatLogRepository chatLogRepository;
    private final UnansweredRepository unansweredRepository;
    private final RagService ragService;

    public CorrectionLearningService(KnowledgeSuggestionRepository suggestionRepository,
                                     ChatLogRepository chatLogRepository,
                                     UnansweredRepository unansweredRepository,
                                     RagService ragService) {
        this.suggestionRepository = suggestionRepository;
        this.chatLogRepository = chatLogRepository;
        this.unansweredRepository = unansweredRepository;
        this.ragService = ragService;
    }

    /**
     * Capture a staff reply as a correction candidate. Finds the latest real
     * customer question (and the bot answer that preceded the human) for this
     * tenant+customer. Returns null when there is nothing learnable.
     */
    @Transactional
    public KnowledgeSuggestion captureStaffReply(Tenant tenant, String waUser, String staffText) {
        if (tenant == null || tenant.getId() == null || waUser == null
                || staffText == null || staffText.trim().isEmpty()) {
            return null;
        }
        List<ChatLog> logs = chatLogRepository
                .findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), waUser);
        String question = null;
        String botAnswer = null;
        for (int i = logs.size() - 1; i >= 0; i--) {
            ChatLog row = logs.get(i);
            if (row == null || row.getQuestion() == null) {
                continue;
            }
            String q = row.getQuestion().trim();
            if (q.isEmpty() || "[staff]".equals(q) || "(voice message)".equals(q)) {
                continue;
            }
            question = q;
            String a = row.getAnswer() == null ? "" : row.getAnswer().trim();
            botAnswer = (a.isEmpty() || "[held]".equals(a) || a.startsWith("[staff]")) ? "" : a;
            break;
        }
        if (question == null) {
            return null;
        }
        // If the human basically repeated the bot, there is nothing to learn.
        if (!botAnswer.isEmpty() && normalize(botAnswer).equals(normalize(staffText))) {
            return null;
        }
        return upsert(tenant.getId(), question, botAnswer, staffText.trim(),
                KnowledgeSuggestion.SOURCE_STAFF_REPLY);
    }

    /** Cluster an unanswered/low-confidence question for owner review. */
    @Transactional
    public KnowledgeSuggestion captureUnanswered(Tenant tenant, String question) {
        if (tenant == null || tenant.getId() == null || question == null || question.trim().isEmpty()) {
            return null;
        }
        return upsert(tenant.getId(), question.trim(), "", "",
                KnowledgeSuggestion.SOURCE_UNANSWERED);
    }

    private KnowledgeSuggestion upsert(Long tenantId, String question, String botAnswer,
                                       String suggestedAnswer, String source) {
        String cluster = clusterKey(question);
        KnowledgeSuggestion existing = suggestionRepository
                .findFirstByTenantIdAndClusterKeyAndStatusOrderByIdDesc(
                        tenantId, cluster, KnowledgeSuggestion.STATUS_PENDING)
                .orElse(null);
        Instant now = Instant.now();
        if (existing != null) {
            existing.setHitCount(existing.getHitCount() + 1);
            existing.setUpdatedAt(now);
            if (suggestedAnswer != null && !suggestedAnswer.isEmpty()) {
                existing.setSuggestedAnswer(suggestedAnswer);
                existing.setSource(source);
            }
            if (botAnswer != null && !botAnswer.isEmpty()) {
                existing.setBotAnswer(botAnswer);
            }
            return suggestionRepository.save(existing);
        }
        KnowledgeSuggestion s = new KnowledgeSuggestion();
        s.setTenantId(tenantId);
        s.setClusterKey(cluster);
        s.setQuestion(question);
        s.setBotAnswer(botAnswer == null ? "" : botAnswer);
        s.setSuggestedAnswer(suggestedAnswer == null ? "" : suggestedAnswer);
        s.setSource(source);
        s.setStatus(KnowledgeSuggestion.STATUS_PENDING);
        s.setHitCount(1);
        s.setCreatedAt(now);
        s.setUpdatedAt(now);
        return suggestionRepository.save(s);
    }

    /**
     * Owner review queue: pending suggestions (most-asked first), merged with
     * legacy unanswered clusters that have no suggestion row yet.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> reviewQueue(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Set<String> seenClusters = new HashSet<String>();
        for (KnowledgeSuggestion s : suggestionRepository
                .findByTenantIdAndStatusOrderByHitCountDescUpdatedAtDesc(
                        tenant.getId(), KnowledgeSuggestion.STATUS_PENDING)) {
            seenClusters.add(s.getClusterKey());
            out.add(view(s));
        }
        for (Unanswered u : unansweredRepository.findByTenantIdOrderByHitCountDesc(tenant.getId())) {
            String cluster = clusterKey(u.getQuestion());
            if (seenClusters.contains(cluster)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", null);
            row.put("question", u.getQuestion());
            row.put("botAnswer", "");
            row.put("suggestedAnswer", "");
            row.put("source", KnowledgeSuggestion.SOURCE_UNANSWERED);
            row.put("status", KnowledgeSuggestion.STATUS_PENDING);
            row.put("hitCount", u.getHitCount());
            row.put("needsAnswer", Boolean.TRUE);
            row.put("createdAt", u.getLastAskedAt() == null ? null : u.getLastAskedAt().toString());
            out.add(row);
        }
        return out;
    }

    /**
     * Approve a suggestion: ingest Q&amp;A into this tenant's knowledge base.
     * {@code editedAnswer} lets the owner fix the human's wording first.
     */
    @Transactional
    public KnowledgeSuggestion approve(Tenant tenant, Long suggestionId, String editedAnswer) {
        KnowledgeSuggestion s = requireOwned(tenant, suggestionId);
        String answer = editedAnswer != null && !editedAnswer.trim().isEmpty()
                ? editedAnswer.trim()
                : (s.getSuggestedAnswer() == null ? "" : s.getSuggestedAnswer().trim());
        if (answer.isEmpty()) {
            throw new IllegalArgumentException("An answer is required before this can be added to knowledge.");
        }
        String content = "Question: " + s.getQuestion() + "\nAnswer: " + answer;
        ragService.ingest(tenant, "Learned: " + clip(s.getQuestion(), 80), content, "correction-learning");
        s.setSuggestedAnswer(answer);
        s.setStatus(KnowledgeSuggestion.STATUS_APPROVED);
        s.setUpdatedAt(Instant.now());
        log.info("Knowledge suggestion {} approved for tenant {}", s.getId(), tenant.getCode());
        return suggestionRepository.save(s);
    }

    @Transactional
    public KnowledgeSuggestion reject(Tenant tenant, Long suggestionId) {
        KnowledgeSuggestion s = requireOwned(tenant, suggestionId);
        s.setStatus(KnowledgeSuggestion.STATUS_REJECTED);
        s.setUpdatedAt(Instant.now());
        return suggestionRepository.save(s);
    }

    /**
     * Approve a legacy unanswered cluster (no suggestion row yet): capture it
     * as a suggestion with the owner's answer, ingest, and clear the legacy row.
     */
    @Transactional
    public KnowledgeSuggestion approveUnanswered(Tenant tenant, String question, String answer) {
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("Question is required.");
        }
        if (answer == null || answer.trim().isEmpty()) {
            throw new IllegalArgumentException("An answer is required before this can be added to knowledge.");
        }
        KnowledgeSuggestion s = upsert(tenant.getId(), question.trim(), "", answer.trim(),
                KnowledgeSuggestion.SOURCE_UNANSWERED);
        KnowledgeSuggestion approved = approve(tenant, s.getId(), answer.trim());
        unansweredRepository.findByTenantIdAndQuestionIgnoreCase(tenant.getId(), question.trim())
                .ifPresent(unansweredRepository::delete);
        return approved;
    }

    /** Reject a legacy unanswered cluster: remove it from the queue. */
    @Transactional
    public boolean rejectUnanswered(Tenant tenant, String question) {
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("Question is required.");
        }
        return unansweredRepository
                .findByTenantIdAndQuestionIgnoreCase(tenant.getId(), question.trim())
                .map(u -> {
                    unansweredRepository.delete(u);
                    return Boolean.TRUE;
                })
                .orElse(Boolean.FALSE);
    }

    private KnowledgeSuggestion requireOwned(Tenant tenant, Long suggestionId) {
        if (suggestionId == null) {
            throw new IllegalArgumentException("Suggestion id is required.");
        }
        KnowledgeSuggestion s = suggestionRepository.findById(suggestionId)
                .orElseThrow(() -> new IllegalArgumentException("Suggestion not found."));
        if (s.getTenantId() == null || !s.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Suggestion not found.");
        }
        return s;
    }

    static Map<String, Object> view(KnowledgeSuggestion s) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", s.getId());
        row.put("question", s.getQuestion());
        row.put("botAnswer", s.getBotAnswer() == null ? "" : s.getBotAnswer());
        row.put("suggestedAnswer", s.getSuggestedAnswer() == null ? "" : s.getSuggestedAnswer());
        row.put("source", s.getSource());
        row.put("status", s.getStatus());
        row.put("hitCount", s.getHitCount());
        row.put("needsAnswer", Boolean.valueOf(
                s.getSuggestedAnswer() == null || s.getSuggestedAnswer().trim().isEmpty()));
        row.put("createdAt", s.getCreatedAt() == null ? null : s.getCreatedAt().toString());
        row.put("updatedAt", s.getUpdatedAt() == null ? null : s.getUpdatedAt().toString());
        return row;
    }

    /** Normalised significant tokens — similar questions land in one cluster. */
    static String clusterKey(String question) {
        if (question == null) {
            return "";
        }
        String normalized = normalize(question);
        List<String> tokens = new ArrayList<String>();
        for (String token : normalized.split(" ")) {
            if (token.length() >= 3 && !STOPWORDS.contains(token) && !tokens.contains(token)) {
                tokens.add(token);
            }
        }
        if (tokens.isEmpty()) {
            return clip(normalized, 120);
        }
        java.util.Collections.sort(tokens);
        String key = String.join(" ", tokens);
        return clip(key, 240);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N} ]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
