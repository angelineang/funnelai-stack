package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.TenantMemory;
import com.clinicbot.repository.KnowledgeSuggestionRepository;
import com.clinicbot.repository.TenantMemoryRepository;
import com.clinicbot.repository.UnansweredRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Muse-style curated memory for one tenant: distilled business facts,
 * preferences and policies in category topic files, versioned with
 * supersede-on-edit, retrieved before answering alongside RAG chunks.
 *
 * <p>Rules: tenant pre-filter on every read/write; superseded/deleted rows
 * never retrieve; corrections/unanswered only become memory after staff
 * approval; IC/payment/secret detail is rejected, never stored.
 */
@Service
public class TenantMemoryService {

    public static final List<String> CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            TenantMemory.CAT_POLICIES, TenantMemory.CAT_PRICING, TenantMemory.CAT_SERVICES,
            TenantMemory.CAT_TONE, TenantMemory.CAT_OPERATIONS, TenantMemory.CAT_GENERAL));

    static final int MAX_SCAN = 500;
    static final int MAX_CONTENT_CHARS = 4000;

    private static final Set<String> STOPWORDS = new HashSet<String>(Arrays.asList(
            "the", "a", "an", "is", "are", "do", "does", "can", "i", "you", "we", "to", "for",
            "of", "and", "or", "what", "how", "much", "many", "when", "where", "please",
            "have", "has", "available", "there", "got", "your", "our", "ada", "tak", "ke",
            "yang", "dan", "untuk", "berapa", "bila", "mana", "boleh", "saya", "anda"));

    private final TenantMemoryRepository repository;
    private KnowledgeSuggestionRepository suggestionRepository;
    private UnansweredRepository unansweredRepository;

    public TenantMemoryService(TenantMemoryRepository repository) {
        this.repository = repository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSuggestionRepository(KnowledgeSuggestionRepository suggestionRepository) {
        this.suggestionRepository = suggestionRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setUnansweredRepository(UnansweredRepository unansweredRepository) {
        this.unansweredRepository = unansweredRepository;
    }

    // ------------------------------------------------------------------
    // CRUD + versioning
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<TenantMemory> list(Tenant tenant, boolean includeHistory) {
        List<TenantMemory> rows = includeHistory
                ? repository.findByTenantIdOrderByUpdatedAtDesc(tenant.getId())
                : repository.findByTenantIdAndStatusOrderByUpdatedAtDesc(
                        tenant.getId(), TenantMemory.STATUS_ACTIVE);
        return rows == null ? Collections.<TenantMemory>emptyList() : rows;
    }

    @Transactional(readOnly = true)
    public long activeCount(Tenant tenant) {
        return tenant == null || tenant.getId() == null ? 0L
                : repository.countByTenantIdAndStatus(tenant.getId(), TenantMemory.STATUS_ACTIVE);
    }

    /**
     * Add a curated fact. If an active fact with the same category+title
     * already exists, this is a correction: the new row is the next version
     * and the old row is superseded (retained, excluded from retrieval).
     */
    @Transactional
    public TenantMemory create(Tenant tenant, String category, String title, String content,
                               String source, String sourceRef, Instant effectiveAt) {
        String cat = normalizeCategory(category);
        String cleanTitle = requireText(title, "A memory title is required.");
        String cleanContent = requireContent(content);
        MemorySafety.requireSafeTenantMemory(cleanTitle, cleanContent);
        String topic = topicKey(cat, cleanTitle);
        TenantMemory previous = repository
                .findFirstByTenantIdAndTopicKeyAndStatusOrderByVersionNoDesc(
                        tenant.getId(), topic, TenantMemory.STATUS_ACTIVE)
                .orElse(null);
        return saveVersion(tenant, previous, cat, cleanTitle, cleanContent,
                normalizeSource(source), sourceRef, effectiveAt);
    }

    /** Edit = new version superseding the old row. History is never rewritten. */
    @Transactional
    public TenantMemory edit(Tenant tenant, Long id, String category, String title,
                             String content, Instant effectiveAt) {
        TenantMemory old = requireOwned(tenant, id);
        if (!TenantMemory.STATUS_ACTIVE.equals(old.getStatus())) {
            throw new IllegalArgumentException("Only the active version can be edited. "
                    + "Add a new memory instead of editing a superseded/deleted version.");
        }
        String cat = category == null || category.trim().isEmpty()
                ? old.getCategory() : normalizeCategory(category);
        String cleanTitle = title == null || title.trim().isEmpty() ? old.getTitle() : title.trim();
        String cleanContent = requireContent(content);
        MemorySafety.requireSafeTenantMemory(cleanTitle, cleanContent);
        if (cat.equals(old.getCategory()) && cleanTitle.equals(old.getTitle())
                && cleanContent.equals(old.getContent())) {
            return old;
        }
        return saveVersion(tenant, old, cat, cleanTitle, cleanContent,
                TenantMemory.SOURCE_MANUAL, old.getSourceRef(),
                effectiveAt == null ? old.getEffectiveAt() : effectiveAt);
    }

    /**
     * Supersede with replacement text, or retire without replacement when
     * content is blank (old fact stops retrieving, history retained).
     */
    @Transactional
    public TenantMemory supersede(Tenant tenant, Long id, String category, String title,
                                  String content, Instant effectiveAt) {
        if (content == null || content.trim().isEmpty()) {
            TenantMemory old = requireOwned(tenant, id);
            if (TenantMemory.STATUS_ACTIVE.equals(old.getStatus())) {
                old.setStatus(TenantMemory.STATUS_SUPERSEDED);
                old.setSupersededAt(Instant.now());
                old.setUpdatedAt(Instant.now());
                repository.save(old);
            }
            return old;
        }
        return edit(tenant, id, category, title, content, effectiveAt);
    }

    /** Soft delete: excluded from retrieval and active lists, kept for audit/history. */
    @Transactional
    public TenantMemory delete(Tenant tenant, Long id) {
        TenantMemory row = requireOwned(tenant, id);
        row.setStatus(TenantMemory.STATUS_DELETED);
        if (row.getSupersededAt() == null) {
            row.setSupersededAt(Instant.now());
        }
        row.setUpdatedAt(Instant.now());
        return repository.save(row);
    }

    /** Version history for one fact, newest first, tenant-scoped. */
    @Transactional(readOnly = true)
    public List<TenantMemory> history(Tenant tenant, Long id) {
        TenantMemory row = requireOwned(tenant, id);
        List<TenantMemory> rows = repository
                .findByTenantIdAndTopicKeyOrderByVersionNoDesc(tenant.getId(), row.getTopicKey());
        // A title/category edit changes the topic key; walk the chain too so
        // history never loses the version that was renamed.
        Map<Long, TenantMemory> byId = new LinkedHashMap<Long, TenantMemory>();
        if (rows != null) {
            for (TenantMemory r : rows) {
                byId.put(r.getId(), r);
            }
        }
        TenantMemory cursor = row;
        while (cursor != null && cursor.getSupersedesId() != null
                && !byId.containsKey(cursor.getSupersedesId())) {
            cursor = repository.findByIdAndTenantId(cursor.getSupersedesId(), tenant.getId()).orElse(null);
            if (cursor != null) {
                byId.put(cursor.getId(), cursor);
            }
        }
        cursor = row;
        while (cursor != null && cursor.getSupersededById() != null
                && !byId.containsKey(cursor.getSupersededById())) {
            cursor = repository.findByIdAndTenantId(cursor.getSupersededById(), tenant.getId()).orElse(null);
            if (cursor != null) {
                byId.put(cursor.getId(), cursor);
            }
        }
        List<TenantMemory> out = new ArrayList<TenantMemory>(byId.values());
        Collections.sort(out, new Comparator<TenantMemory>() {
            public int compare(TenantMemory a, TenantMemory b) {
                int v = Integer.compare(b.getVersionNo(), a.getVersionNo());
                if (v != 0) return v;
                Instant x = a.getCreatedAt(), y = b.getCreatedAt();
                return x == null || y == null ? 0 : y.compareTo(x);
            }
        });
        return out;
    }

    private TenantMemory saveVersion(Tenant tenant, TenantMemory previous, String category,
                                     String title, String content, String source,
                                     String sourceRef, Instant effectiveAt) {
        Instant now = Instant.now();
        TenantMemory row = new TenantMemory();
        row.setTenantId(tenant.getId());
        row.setCategory(category);
        row.setTitle(clip(title, 191));
        row.setTopicKey(topicKey(category, title));
        row.setContent(content);
        row.setSource(source);
        row.setSourceRef(sourceRef == null || sourceRef.trim().isEmpty() ? null : clip(sourceRef.trim(), 64));
        row.setStatus(TenantMemory.STATUS_ACTIVE);
        row.setVersionNo(previous == null ? 1 : previous.getVersionNo() + 1);
        row.setSupersedesId(previous == null ? null : previous.getId());
        row.setEffectiveAt(effectiveAt);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        TenantMemory saved = repository.save(row);
        if (previous != null && TenantMemory.STATUS_ACTIVE.equals(previous.getStatus())) {
            previous.setStatus(TenantMemory.STATUS_SUPERSEDED);
            previous.setSupersededAt(now);
            previous.setSupersededById(saved.getId());
            previous.setUpdatedAt(now);
            repository.save(previous);
        }
        return saved;
    }

    private TenantMemory requireOwned(Tenant tenant, Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Memory id is required.");
        }
        return repository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Memory not found."));
    }

    // ------------------------------------------------------------------
    // Learning-loop proposals (staff approve before anything is saved)
    // ------------------------------------------------------------------

    /**
     * Pending correction/unanswered proposals for the Memory tab + digest.
     * Derived from the existing review queue so there is one queue, not two:
     * approving as memory marks the suggestion approved; rejecting uses the
     * existing suggestion reject path.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> proposals(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (suggestionRepository == null || tenant == null || tenant.getId() == null) {
            return out;
        }
        // Same pending queue as the learning digest, read directly here to
        // avoid a service cycle (correction learning -> RAG -> memory).
        Set<String> seenQuestions = new HashSet<String>();
        List<KnowledgeSuggestion> pending = suggestionRepository
                .findByTenantIdAndStatusOrderByHitCountDescUpdatedAtDesc(
                        tenant.getId(), KnowledgeSuggestion.STATUS_PENDING);
        if (pending != null) {
            for (KnowledgeSuggestion s : pending) {
                seenQuestions.add(MemorySafety.lower(s.getQuestion()).trim());
                Map<String, Object> p = new LinkedHashMap<String, Object>();
                p.put("id", s.getId());
                p.put("question", s.getQuestion());
                p.put("botAnswer", s.getBotAnswer() == null ? "" : s.getBotAnswer());
                p.put("suggestedAnswer", s.getSuggestedAnswer() == null ? "" : s.getSuggestedAnswer());
                p.put("source", s.getSource());
                p.put("status", s.getStatus());
                p.put("hitCount", s.getHitCount());
                p.put("needsAnswer", Boolean.valueOf(
                        s.getSuggestedAnswer() == null || s.getSuggestedAnswer().trim().isEmpty()));
                p.put("createdAt", s.getCreatedAt() == null ? null : s.getCreatedAt().toString());
                addProposalMeta(p);
                out.add(p);
            }
        }
        if (unansweredRepository != null) {
            List<com.clinicbot.domain.Unanswered> legacy =
                    unansweredRepository.findByTenantIdOrderByHitCountDesc(tenant.getId());
            if (legacy != null) {
                for (com.clinicbot.domain.Unanswered u : legacy) {
                    if (u.getQuestion() == null
                            || seenQuestions.contains(MemorySafety.lower(u.getQuestion()).trim())) {
                        continue;
                    }
                    Map<String, Object> p = new LinkedHashMap<String, Object>();
                    p.put("id", null);
                    p.put("question", u.getQuestion());
                    p.put("botAnswer", "");
                    p.put("suggestedAnswer", "");
                    p.put("source", KnowledgeSuggestion.SOURCE_UNANSWERED);
                    p.put("status", KnowledgeSuggestion.STATUS_PENDING);
                    p.put("hitCount", u.getHitCount());
                    p.put("needsAnswer", Boolean.TRUE);
                    p.put("createdAt", u.getLastAskedAt() == null ? null : u.getLastAskedAt().toString());
                    addProposalMeta(p);
                    out.add(p);
                }
            }
        }
        return out;
    }

    private static void addProposalMeta(Map<String, Object> p) {
        String question = String.valueOf(p.get("question"));
        String answer = p.get("suggestedAnswer") == null ? "" : String.valueOf(p.get("suggestedAnswer"));
        p.put("suggestedCategory", suggestCategory(question + " " + answer));
        p.put("suggestedTitle", clip(question, 90));
        p.put("sensitive", Boolean.valueOf(
                MemorySafety.containsIdentifierOrSecret(question + " " + answer)));
    }

    /** Approve one proposal into curated memory. Nothing auto-saves. */
    @Transactional
    public TenantMemory approveProposal(Tenant tenant, Long suggestionId, String category,
                                        String title, String content) {
        if (suggestionRepository == null) {
            throw new IllegalStateException("Learning queue is unavailable.");
        }
        KnowledgeSuggestion s = suggestionRepository.findById(suggestionId == null ? -1L : suggestionId)
                .orElseThrow(() -> new IllegalArgumentException("Proposal not found."));
        if (s.getTenantId() == null || !s.getTenantId().equals(tenant.getId())
                || !KnowledgeSuggestion.STATUS_PENDING.equals(s.getStatus())) {
            throw new IllegalArgumentException("Proposal not found.");
        }
        String answer = content != null && !content.trim().isEmpty()
                ? content.trim()
                : (s.getSuggestedAnswer() == null ? "" : s.getSuggestedAnswer().trim());
        if (answer.isEmpty()) {
            throw new IllegalArgumentException("Write the correct fact before saving it as memory.");
        }
        String cat = category == null || category.trim().isEmpty()
                ? suggestCategory(s.getQuestion() + " " + answer) : category;
        String cleanTitle = title == null || title.trim().isEmpty() ? clip(s.getQuestion(), 90) : title;
        // Curated fact states the answer; the question is provenance, not a chat dump.
        String fact = answer;
        TenantMemory saved = create(tenant, cat, cleanTitle, fact,
                KnowledgeSuggestion.SOURCE_UNANSWERED.equals(s.getSource())
                        ? TenantMemory.SOURCE_UNANSWERED : TenantMemory.SOURCE_CORRECTION,
                "suggestion:" + s.getId(), null);
        s.setSuggestedAnswer(answer);
        s.setStatus(KnowledgeSuggestion.STATUS_APPROVED);
        s.setUpdatedAt(Instant.now());
        suggestionRepository.save(s);
        return saved;
    }

    /** Approve a legacy unanswered question (no suggestion row yet) as memory. */
    @Transactional
    public TenantMemory approveUnansweredProposal(Tenant tenant, String question, String category,
                                                  String title, String content) {
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("Question is required.");
        }
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("Write the correct fact before saving it as memory.");
        }
        String cat = category == null || category.trim().isEmpty()
                ? suggestCategory(question + " " + content) : category;
        String cleanTitle = title == null || title.trim().isEmpty() ? clip(question, 90) : title;
        TenantMemory saved = create(tenant, cat, cleanTitle, content.trim(),
                TenantMemory.SOURCE_UNANSWERED, "unanswered", null);
        if (unansweredRepository != null) {
            unansweredRepository.findByTenantIdAndQuestionIgnoreCase(tenant.getId(), question.trim())
                    .ifPresent(unansweredRepository::delete);
        }
        return saved;
    }

    static String suggestCategory(String text) {
        String t = MemorySafety.lower(text);
        if (containsAny(t, "price", "harga", "rm", "cost", "fee", "多少钱", "价格", "价钱", "yuran")) {
            return TenantMemory.CAT_PRICING;
        }
        if (containsAny(t, "policy", "refund", "cancel", "reschedule", "deposit", "polisi",
                "退款", "取消", "改期", "订金")) {
            return TenantMemory.CAT_POLICIES;
        }
        if (containsAny(t, "tone", "reply style", "greeting", "语气", "问候", "nada")) {
            return TenantMemory.CAT_TONE;
        }
        if (containsAny(t, "hour", "open", "close", "location", "address", "parking",
                "营业", "几点开", "地址", "waktu operasi", "buka", "lokasi")) {
            return TenantMemory.CAT_OPERATIONS;
        }
        if (containsAny(t, "service", "treatment", "package", "menu", "product",
                "服务", "套餐", "菜单", "perkhidmatan", "pakej")) {
            return TenantMemory.CAT_SERVICES;
        }
        return TenantMemory.CAT_GENERAL;
    }

    // ------------------------------------------------------------------
    // Retrieval (alongside RAG, curated facts first)
    // ------------------------------------------------------------------

    /**
     * Relevant active curated memory as prompt passages, best first.
     * Deterministic token/CJK scoring over this tenant's active rows only;
     * superseded/deleted/future-effective rows are excluded. A fact needs a
     * real topic overlap, except TONE preferences which always apply.
     */
    @Transactional(readOnly = true)
    public List<RagPassage> search(Tenant tenant, String question, int limit) {
        if (tenant == null || tenant.getId() == null || question == null || question.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<TenantMemory> rows = repository.findByTenantIdAndStatusOrderByUpdatedAtDesc(
                tenant.getId(), TenantMemory.STATUS_ACTIVE);
        return rank(rows, question, limit, Instant.now());
    }

    static List<RagPassage> rank(List<TenantMemory> rows, String question, int limit, Instant now) {
        List<Scored> scored = new ArrayList<Scored>();
        if (rows == null) {
            return Collections.emptyList();
        }
        int scanned = 0;
        for (TenantMemory row : rows) {
            if (scanned++ >= MAX_SCAN) {
                break;
            }
            if (row == null || !TenantMemory.STATUS_ACTIVE.equals(row.getStatus())) {
                continue;
            }
            if (row.getEffectiveAt() != null && now != null && row.getEffectiveAt().isAfter(now)) {
                continue;
            }
            // Opening/rest hours come from Booking calendar settings directly;
            // an old approved Memory copy must never override them.
            if (isOpeningHoursFact(row)) {
                continue;
            }
            double score = relevance(question, row);
            boolean tone = TenantMemory.CAT_TONE.equals(row.getCategory());
            if (score <= 0.0d && !tone) {
                continue;
            }
            scored.add(new Scored(row, tone && score <= 0.0d ? 0.15d : score));
        }
        Collections.sort(scored, new Comparator<Scored>() {
            public int compare(Scored a, Scored b) {
                int s = Double.compare(b.score, a.score);
                if (s != 0) return s;
                Instant x = a.row.getUpdatedAt(), y = b.row.getUpdatedAt();
                return x == null || y == null ? 0 : y.compareTo(x);
            }
        });
        int cap = Math.max(1, Math.min(limit, 5));
        List<RagPassage> out = new ArrayList<RagPassage>();
        for (int i = 0; i < scored.size() && out.size() < cap; i++) {
            out.add(toPassage(scored.get(i).row, scored.get(i).score));
        }
        return out;
    }

    static boolean isOpeningHoursFact(TenantMemory row) {
        String title = MemorySafety.lower(row.getTitle());
        String ref = row.getSourceRef() == null ? "" : row.getSourceRef();
        return "setup:workingHours".equals(ref)
                || (ref.startsWith("setup:branch:") && ref.endsWith(":hours"))
                || title.equals("opening hours") || title.endsWith(" opening hours");
    }

    static RagPassage toPassage(TenantMemory row, double score) {
        RagPassage p = new RagPassage();
        p.setContent(row.getTitle() + ": " + row.getContent());
        p.setTitle(row.getTitle());
        p.setSource("curated-memory:" + MemorySafety.lower(row.getSource()));
        p.setDocumentKey("tenant-memory:" + row.getTopicKey());
        p.setUploadedAt(row.getUpdatedAt());
        p.setVersion(row.getVersionNo());
        p.setEffectiveAt(row.getEffectiveAt());
        p.setSectionPath(row.getCategory());
        p.setSuperseded(false);
        // Curated facts outrank chunks in budget packing; score stays honest
        // as the memory relevance, boosted into a band above chunk scores.
        p.setScore(2.0d + Math.min(1.0d, score));
        p.setCosine(Math.min(1.0d, score));
        p.setLexical(score);
        p.setKeyword(true);
        p.setMemoryId(row.getId());
        p.setMemoryCategory(row.getCategory());
        p.setMemoryVersion(row.getVersionNo());
        p.setCuratedMemory(true);
        return p;
    }

    /** 0..~1 topic overlap; title/category hits weigh more than body hits. */
    static double relevance(String question, TenantMemory row) {
        Set<String> q = tokens(question);
        if (q.isEmpty() && !hasCjk(question)) {
            return 0.0d;
        }
        double score = 0.0d;
        Set<String> title = tokens(row.getTitle());
        Set<String> body = tokens(row.getContent());
        for (String token : q) {
            if (title.contains(token)) {
                score += 0.45d;
            } else if (body.contains(token)) {
                score += 0.25d;
            }
        }
        String qLower = MemorySafety.lower(question);
        String titleLower = MemorySafety.lower(row.getTitle());
        String bodyLower = MemorySafety.lower(row.getContent());
        for (String phrase : cjkPhrases(question)) {
            if (titleLower.contains(phrase)) {
                score += 0.45d;
            } else if (bodyLower.contains(phrase)) {
                score += 0.25d;
            }
        }
        if (TenantMemory.CAT_PRICING.equals(row.getCategory())
                && containsAny(qLower, "price", "harga", "how much", "多少钱", "价格", "价钱")) {
            score += 0.2d;
        }
        if (TenantMemory.CAT_OPERATIONS.equals(row.getCategory())
                && containsAny(qLower, "hour", "open", "close", "几点", "营业", "buka", "tutup")) {
            score += 0.2d;
        }
        return Math.min(1.0d, score);
    }

    static Set<String> tokens(String text) {
        Set<String> out = new HashSet<String>();
        if (text == null) {
            return out;
        }
        for (String token : MemorySafety.lower(text).split("[^\\p{L}\\p{N}]+")) {
            if (token.length() >= 3 && !STOPWORDS.contains(token)) {
                out.add(token);
            }
        }
        return out;
    }

    private static boolean hasCjk(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) return true;
        }
        return false;
    }

    /** CJK bigrams so Chinese questions match Chinese memory without spaces. */
    static List<String> cjkPhrases(String text) {
        List<String> out = new ArrayList<String>();
        if (text == null) return out;
        StringBuilder run = new StringBuilder();
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : ' ';
            if (c >= 0x4E00 && c <= 0x9FFF) {
                run.append(c);
            } else {
                for (int j = 0; j + 1 < run.length(); j++) {
                    String bigram = run.substring(j, j + 2);
                    if (!out.contains(bigram)) out.add(bigram);
                }
                run.setLength(0);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Views / helpers
    // ------------------------------------------------------------------

    public static Map<String, Object> view(TenantMemory row) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", row.getId());
        out.put("category", row.getCategory());
        out.put("title", row.getTitle());
        out.put("content", row.getContent());
        out.put("source", row.getSource());
        out.put("sourceRef", row.getSourceRef());
        out.put("status", row.getStatus());
        out.put("version", row.getVersionNo());
        out.put("supersedesId", row.getSupersedesId());
        out.put("supersededById", row.getSupersededById());
        out.put("supersededAt", row.getSupersededAt() == null ? null : row.getSupersededAt().toString());
        out.put("effectiveAt", row.getEffectiveAt() == null ? null : row.getEffectiveAt().toString());
        out.put("createdAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
        out.put("updatedAt", row.getUpdatedAt() == null ? null : row.getUpdatedAt().toString());
        return out;
    }

    static String normalizeCategory(String category) {
        String cat = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        return CATEGORIES.contains(cat) ? cat : TenantMemory.CAT_GENERAL;
    }

    static String normalizeSource(String source) {
        String s = source == null ? "" : source.trim().toUpperCase(Locale.ROOT);
        if (TenantMemory.SOURCE_CORRECTION.equals(s) || TenantMemory.SOURCE_KNOWLEDGE.equals(s)
                || TenantMemory.SOURCE_UNANSWERED.equals(s)) {
            return s;
        }
        return TenantMemory.SOURCE_MANUAL;
    }

    static String topicKey(String category, String title) {
        String normalized = MemorySafety.lower(title)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", "-");
        return clip(normalizeCategory(category) + ":" + normalized, 255);
    }

    private static String requireText(String value, String message) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private static String requireContent(String content) {
        String clean = requireText(content, "Memory content is required.");
        return clean.length() > MAX_CONTENT_CHARS ? clean.substring(0, MAX_CONTENT_CHARS) : clean;
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static final class Scored {
        final TenantMemory row;
        final double score;
        Scored(TenantMemory row, double score) {
            this.row = row;
            this.score = score;
        }
    }
}
