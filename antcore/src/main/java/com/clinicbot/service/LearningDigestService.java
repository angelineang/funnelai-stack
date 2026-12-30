package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.LearningDigest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LearningDigestRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Daily learning auto-reminder digest (portal only, no WhatsApp/email).
 * A snapshot is generated at 09:00 Asia/Kuala_Lumpur for every tenant;
 * the portal can also ask on demand, in which case today's digest is
 * computed live so it is never stale-empty before the 9am run.
 */
@Service
public class LearningDigestService {

    private static final Logger log = LoggerFactory.getLogger(LearningDigestService.class);
    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    static final int TOP_LIMIT = 5;

    private final CorrectionLearningService correctionLearningService;
    private final LearningDigestRepository digestRepository;
    private final TenantRepository tenantRepository;
    private KnowledgeChunkRepository knowledgeChunkRepository;
    private TenantMemoryService tenantMemoryService;
    private MemorySeedService memorySeedService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMemorySeedService(MemorySeedService memorySeedService) {
        this.memorySeedService = memorySeedService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantMemoryService(TenantMemoryService tenantMemoryService) {
        this.tenantMemoryService = tenantMemoryService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setKnowledgeChunkRepository(KnowledgeChunkRepository repository) {
        this.knowledgeChunkRepository = repository;
    }

    public LearningDigestService(CorrectionLearningService correctionLearningService,
                                 LearningDigestRepository digestRepository,
                                 TenantRepository tenantRepository) {
        this.correctionLearningService = correctionLearningService;
        this.digestRepository = digestRepository;
        this.tenantRepository = tenantRepository;
    }

    /** 09:00 Malaysia time, every day. */
    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Kuala_Lumpur")
    public void generateDailyDigests() {
        LocalDate today = LocalDate.now(ZONE);
        int made = 0;
        for (Tenant tenant : tenantRepository.findAll()) {
            if (tenant == null || tenant.getId() == null || !tenant.isActive()) {
                continue;
            }
            try {
                snapshot(tenant, today, Instant.now());
                made++;
            } catch (Exception e) {
                log.warn("Learning digest failed for tenant {}: {}", tenant.getCode(), e.getMessage());
            }
        }
        log.info("Learning digests generated for {} tenants on {}", made, today);
    }

    /** Today's digest: the 9am snapshot when present, otherwise live-computed. */
    @Transactional
    public Map<String, Object> digestFor(Tenant tenant) {
        return digestFor(tenant, Instant.now());
    }

    @Transactional
    public Map<String, Object> digestFor(Tenant tenant, Instant now) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        LearningDigest saved = digestRepository
                .findByTenantIdAndDigestDate(tenant.getId(), today.toString())
                .orElse(null);
        if (saved != null) {
            return view(tenant, saved, true, now);
        }
        return view(tenant, compute(tenant, today, now), false, now);
    }

    /** Create or refresh the snapshot row for one tenant/date. */
    @Transactional
    public LearningDigest snapshot(Tenant tenant, LocalDate date, Instant now) {
        LearningDigest fresh = compute(tenant, date, now);
        LearningDigest saved = digestRepository
                .findByTenantIdAndDigestDate(tenant.getId(), date.toString())
                .orElse(null);
        if (saved == null) {
            return digestRepository.save(fresh);
        }
        saved.setPendingCount(fresh.getPendingCount());
        saved.setUnansweredCount(fresh.getUnansweredCount());
        saved.setCorrectionsCount(fresh.getCorrectionsCount());
        saved.setOldestPendingAt(fresh.getOldestPendingAt());
        saved.setTopQuestions(fresh.getTopQuestions());
        return digestRepository.save(saved);
    }

    /** Live counts from the tenant's review queue. Tenant-scoped by construction. */
    LearningDigest compute(Tenant tenant, LocalDate date, Instant now) {
        List<Map<String, Object>> queue = correctionLearningService.reviewQueue(tenant);
        int unanswered = 0;
        int corrections = 0;
        Instant oldest = null;
        List<String> top = new ArrayList<String>();
        for (Map<String, Object> row : queue) {
            String source = String.valueOf(row.get("source"));
            if (KnowledgeSuggestion.SOURCE_UNANSWERED.equals(source)) {
                unanswered++;
            } else {
                corrections++;
            }
            Instant created = parseInstant(row.get("createdAt"));
            if (created != null && (oldest == null || created.isBefore(oldest))) {
                oldest = created;
            }
            if (top.size() < TOP_LIMIT && row.get("question") != null) {
                top.add(maskPii(String.valueOf(row.get("question"))));
            }
        }
        LearningDigest d = new LearningDigest();
        d.setTenantId(tenant.getId());
        d.setDigestDate(date.toString());
        d.setPendingCount(queue.size());
        d.setUnansweredCount(unanswered);
        d.setCorrectionsCount(corrections);
        d.setOldestPendingAt(oldest);
        d.setTopQuestions(String.join("\n", top));
        d.setCreatedAt(now);
        return d;
    }

    private Map<String, Object> view(Tenant tenant, LearningDigest d, boolean snapshot, Instant now) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("date", d.getDigestDate());
        out.put("zone", ZONE.getId());
        out.put("snapshot", Boolean.valueOf(snapshot));
        out.put("pendingCount", d.getPendingCount());
        out.put("unansweredCount", d.getUnansweredCount());
        out.put("correctionsCount", d.getCorrectionsCount());
        out.put("oldestPendingAt", d.getOldestPendingAt() == null ? null : d.getOldestPendingAt().toString());
        out.put("oldestPendingAgeDays", d.getOldestPendingAt() == null ? null
                : Long.valueOf(Math.max(0L, Duration.between(d.getOldestPendingAt(), now).toDays())));
        List<String> top = new ArrayList<String>();
        if (d.getTopQuestions() != null && !d.getTopQuestions().trim().isEmpty()) {
            for (String q : d.getTopQuestions().split("\n")) {
                if (!q.trim().isEmpty()) {
                    top.add(q.trim());
                }
            }
        }
        out.put("topQuestions", top);
        // Stage B: knowledge conflicts staff should review (old vs new
        // values; the bot already uses the newest). Computed live so a
        // conflict resolved by a re-upload disappears immediately.
        List<Map<String, Object>> conflicts = knowledgeConflicts(tenant);
        out.put("knowledgeConflicts", conflicts);
        out.put("knowledgeConflictCount", Integer.valueOf(conflicts.size()));
        // Curated-memory proposals: same pending queue, staff approve before
        // anything is saved as memory (Memory tab / Review modal). Live so a
        // proposal approved in the Memory tab disappears from the digest.
        List<Map<String, Object>> proposals = new ArrayList<Map<String, Object>>();
        long activeMemory = 0L;
        if (tenantMemoryService != null) {
            try {
                for (Map<String, Object> proposal : tenantMemoryService.proposals(tenant)) {
                    if (proposals.size() >= TOP_LIMIT) break;
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", proposal.get("id"));
                    row.put("question", maskPii(String.valueOf(proposal.get("question"))));
                    row.put("source", proposal.get("source"));
                    row.put("suggestedCategory", proposal.get("suggestedCategory"));
                    row.put("hitCount", proposal.get("hitCount"));
                    proposals.add(row);
                }
                activeMemory = tenantMemoryService.activeCount(tenant);
            } catch (RuntimeException ignored) {
                proposals.clear();
            }
        }
        out.put("memoryProposals", proposals);
        long seedPending = 0L;
        if (memorySeedService != null) {
            try {
                seedPending = memorySeedService.pendingTenantCount(tenant);
            } catch (RuntimeException ignored) {
                seedPending = 0L;
            }
        }
        out.put("seedProposalCount", Long.valueOf(seedPending));
        out.put("memoryProposalCount", Long.valueOf(d.getPendingCount() + seedPending));
        out.put("tenantMemoryCount", Long.valueOf(activeMemory));
        out.put("generatedAt", d.getCreatedAt() == null ? null : d.getCreatedAt().toString());
        return out;
    }

    /** Same-topic fact conflicts in stored knowledge, newest version winning. */
    List<Map<String, Object>> knowledgeConflicts(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (knowledgeChunkRepository == null || tenant == null || tenant.getId() == null) {
            return out;
        }
        List<KnowledgeChunk> chunks =
                knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        if (chunks == null) {
            return out;
        }
        List<KnowledgeConflictDetector.View> views = new ArrayList<KnowledgeConflictDetector.View>();
        for (int i = 0; i < chunks.size() && i < 3000; i++) {
            views.add(KnowledgeConflictDetector.ofChunk(chunks.get(i)));
        }
        for (KnowledgeConflictDetector.Conflict conflict
                : KnowledgeConflictDetector.detect(views, TOP_LIMIT)) {
            out.add(conflict.toMap());
        }
        return out;
    }

    private static Instant parseInstant(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    /** Mask Malaysian IC, phone numbers and emails in displayed questions. */
    static String maskPii(String text) {
        if (text == null) {
            return "";
        }
        String out = text.replaceAll("\\b\\d{6}-\\d{2}-\\d{4}\\b", "[IC]");
        out = out.replaceAll("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", "[email]");
        out = out.replaceAll("(\\+?60|0)1\\d[- ]?\\d{3,4}[- ]?\\d{4}", "[phone]");
        out = out.replaceAll("\\b\\d{10,12}\\b", "[number]");
        return out;
    }
}
