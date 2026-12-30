package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeTombstone;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeTombstoneRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stores admin text in the company knowledge base. Long text is split so search can use each part.
 * The included allowance is checked here, before any row is written.
 * Demo seeding calls {@link RagService#ingest} directly and is not capped.
 *
 * <p>Stage A ingest hygiene: every document and chunk gets a SHA-256 content
 * hash. Re-uploading identical content for the same company is skipped (no
 * duplicate chunks compete in search). Re-uploading a changed file with the
 * same file name and title replaces the old version's chunks in the same
 * transaction and bumps the version, so stale prices do not linger beside
 * new ones. Partial overlap (some sections already stored) is reported as a
 * warning instead of silently duplicating.
 *
 * <p>Stage B: a changed same-topic fact (hours, policy, date, number, price)
 * in another document marks the older chunk superseded so retrieval uses
 * the newest value, and the conflict is reported to staff with old vs new
 * values. Replaced versions leave a tombstone audit record. New chunks are
 * written before the replaced version is removed, inside one transaction,
 * so the swap is atomic: search never sees a half-replaced document and a
 * failed ingest rolls the whole swap back.
 */
@Service
public class KnowledgeIngestService {

    static final int PART_CHARS = HeadingChunker.PART_CHARS;
    static final int MAX_PARTS = HeadingChunker.MAX_PARTS;
    /** Neighboring chunks share context so a sentence cut at the boundary is still in the next chunk. */
    static final int OVERLAP_CHARS = HeadingChunker.OVERLAP_CHARS;

    private final RagService ragService;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final SubscriptionBillingService subscriptionBillingService;
    private KnowledgeTombstoneRepository knowledgeTombstoneRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setKnowledgeTombstoneRepository(KnowledgeTombstoneRepository repository) {
        this.knowledgeTombstoneRepository = repository;
    }

    public KnowledgeIngestService(RagService ragService,
                                  KnowledgeChunkRepository knowledgeChunkRepository,
                                  SubscriptionBillingService subscriptionBillingService) {
        this.ragService = ragService;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.subscriptionBillingService = subscriptionBillingService;
    }

    /** Outcome of one ingest, including dedupe/replace reporting for the Train bot UI. */
    public static final class IngestResult {
        private final int chunks;
        private final boolean duplicate;
        private final int replacedChunks;
        private final List<String> replacedDocumentKeys;
        private final String documentHash;
        private final int version;
        private final Instant effectiveAt;
        private final String warning;
        private final java.util.List<java.util.Map<String, Object>> conflicts;
        private final int supersededChunks;

        IngestResult(int chunks, boolean duplicate, int replacedChunks,
                     List<String> replacedDocumentKeys, String documentHash, int version,
                     Instant effectiveAt, String warning) {
            this(chunks, duplicate, replacedChunks, replacedDocumentKeys, documentHash, version,
                    effectiveAt, warning, new ArrayList<java.util.Map<String, Object>>(), 0);
        }

        IngestResult(int chunks, boolean duplicate, int replacedChunks,
                     List<String> replacedDocumentKeys, String documentHash, int version,
                     Instant effectiveAt, String warning,
                     java.util.List<java.util.Map<String, Object>> conflicts, int supersededChunks) {
            this.chunks = chunks;
            this.duplicate = duplicate;
            this.replacedChunks = replacedChunks;
            this.replacedDocumentKeys = replacedDocumentKeys;
            this.documentHash = documentHash;
            this.version = version;
            this.effectiveAt = effectiveAt;
            this.warning = warning;
            this.conflicts = conflicts == null
                    ? new ArrayList<java.util.Map<String, Object>>() : conflicts;
            this.supersededChunks = supersededChunks;
        }

        public int getChunks() { return chunks; }
        /** True when identical content was already stored and nothing was added. */
        public boolean isDuplicate() { return duplicate; }
        public int getReplacedChunks() { return replacedChunks; }
        public List<String> getReplacedDocumentKeys() { return replacedDocumentKeys; }
        public String getDocumentHash() { return documentHash; }
        public int getVersion() { return version; }
        public Instant getEffectiveAt() { return effectiveAt; }
        /** Staff-facing duplicate/replace warning, or null when the ingest was clean. */
        public String getWarning() { return warning; }
        /** Same-topic fact conflicts this ingest resolved (old vs new values). */
        public java.util.List<java.util.Map<String, Object>> getConflicts() { return conflicts; }
        /** Older chunks marked superseded by this ingest (kept for audit, hidden from retrieval). */
        public int getSupersededChunks() { return supersededChunks; }
    }

    public int ingestText(Tenant tenant, String title, String content, String source) {
        return ingestText(tenant, title, content, source, null);
    }

    public int ingestText(Tenant tenant, String title, String content, String source, String documentKey) {
        return ingestTextResult(tenant, title, content, source, documentKey, null).getChunks();
    }

    /**
     * Ingests one document with dedupe/replace and metadata. The delete of a
     * replaced version and the insert of the new chunks share one transaction,
     * so search never sees a half-replaced document.
     */
    @Transactional
    public IngestResult ingestTextResult(Tenant tenant, String title, String content, String source,
                                         String documentKey, String uploadedBy) {
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new IllegalArgumentException("Add a title for this knowledge.");
        }
        if (cleanTitle.length() > 220) {
            cleanTitle = cleanTitle.substring(0, 220);
        }
        List<HeadingChunker.Part> parts = HeadingChunker.chunk(cleanTitle, content);
        String cleanSource = source == null || source.trim().isEmpty() ? "manual" : source.trim();
        if (cleanSource.length() > 255) {
            cleanSource = cleanSource.substring(0, 255);
        }
        String documentHash = KnowledgeContentHash.sha256(content);
        String owner = uploadedBy == null || uploadedBy.trim().isEmpty()
                ? tenant.getCode() : uploadedBy.trim();
        if (owner != null && owner.length() > 255) {
            owner = owner.substring(0, 255);
        }

        // Identical re-upload: skip, keep the stored version, warn the staff member.
        List<KnowledgeChunk> identical =
                knowledgeChunkRepository.findByTenantIdAndDocumentHash(tenant.getId(), documentHash);
        if (identical != null && !identical.isEmpty()) {
            int version = maxVersion(identical);
            Instant effectiveAt = earliestEffective(identical);
            return new IngestResult(0, true, 0, new ArrayList<String>(), documentHash, version,
                    effectiveAt,
                    "This exact content is already stored (version " + version
                            + "). Nothing was added, so no duplicate was created.");
        }

        // Changed re-upload of the same file (same file name + title), or an
        // explicit re-ingest under the same document key, replaces the old version.
        List<KnowledgeChunk> replaced = replaceCandidates(tenant.getId(), cleanSource, cleanTitle, documentKey);
        int version = replaced.isEmpty() ? 1 : maxVersion(replaced) + 1;

        long stored = knowledgeChunkRepository.countByTenantId(tenant.getId());
        KnowledgeQuota.requireRoom(stored - replaced.size(), parts.size(),
                KnowledgeQuota.limit(tenant.getKnowledgePlan()));

        String key = documentKey == null ? "" : documentKey.trim();
        if (key.isEmpty()) {
            key = UUID.randomUUID().toString();
        } else if (key.length() > 64) {
            key = key.substring(0, 64);
        }
        Instant effectiveAt = Instant.now();

        // Stage B conflict check against everything already stored (bounded
        // scan, newest first). Replaced chunks are reported as conflicts too,
        // but they are deleted by the swap rather than marked superseded.
        List<KnowledgeChunk> existing = existingChunks(tenant.getId());
        Set<Long> replacedIds = new LinkedHashSet<Long>();
        for (int i = 0; i < replaced.size(); i++) {
            if (replaced.get(i).getId() != null) {
                replacedIds.add(replaced.get(i).getId());
            }
        }
        List<KnowledgeConflictDetector.Conflict> conflicts =
                new ArrayList<KnowledgeConflictDetector.Conflict>();
        Set<Long> supersedeIds = new LinkedHashSet<Long>();
        Set<String> conflictKeys = new LinkedHashSet<String>();
        for (int i = 0; i < parts.size(); i++) {
            HeadingChunker.Part part = parts.get(i);
            KnowledgeConflictDetector.View newView = KnowledgeConflictDetector.ofNewPart(
                    cleanTitle, part.getSectionPath(), cleanSource, key, version, effectiveAt,
                    part.getText());
            for (int j = 0; j < existing.size(); j++) {
                KnowledgeChunk old = existing.get(j);
                if (old.getSupersededAt() != null) {
                    continue;
                }
                if (key.equals(old.getDocumentKey())) {
                    continue;
                }
                List<KnowledgeConflictDetector.Conflict> found = KnowledgeConflictDetector
                        .conflictsBetween(KnowledgeConflictDetector.ofChunk(old), newView);
                for (int c = 0; c < found.size(); c++) {
                    KnowledgeConflictDetector.Conflict conflict = found.get(c);
                    String dedupe = conflict.topic + "|" + conflict.kind + "|"
                            + conflict.oldValue + "|" + conflict.newValue;
                    if (conflictKeys.add(dedupe)) {
                        conflicts.add(conflict);
                    }
                    if (old.getId() != null && !replacedIds.contains(old.getId())) {
                        supersedeIds.add(old.getId());
                    }
                }
            }
        }

        String warning = null;
        if (!replaced.isEmpty()) {
            warning = "Replaced the previous version of \"" + cleanTitle + "\" ("
                    + replaced.size() + " old section" + (replaced.size() == 1 ? "" : "s")
                    + " removed). This is now version " + version + ".";
        } else {
            int overlap = overlappingChunks(tenant.getId(), parts);
            if (overlap > 0) {
                warning = overlap + " section" + (overlap == 1 ? " is" : "s are")
                        + " identical to knowledge already stored. Check for duplicates in the list below.";
            }
        }
        if (!conflicts.isEmpty()) {
            StringBuilder note = new StringBuilder();
            note.append("Conflict check: ").append(conflicts.size())
                    .append(conflicts.size() == 1 ? " older fact" : " older facts")
                    .append(" superseded by this version. ");
            int shown = Math.min(3, conflicts.size());
            for (int i = 0; i < shown; i++) {
                if (i > 0) {
                    note.append(' ');
                }
                note.append(conflicts.get(i).describe());
            }
            if (conflicts.size() > shown) {
                note.append(" See the conflict list in Train the bot for the rest.");
            }
            warning = warning == null ? note.toString() : warning + " " + note.toString();
        }

        Set<String> replacedKeys = new LinkedHashSet<String>();
        for (int i = 0; i < replaced.size(); i++) {
            String replacedKey = replaced.get(i).getDocumentKey();
            if (replacedKey != null && !replacedKey.trim().isEmpty()) {
                replacedKeys.add(replacedKey.trim());
            }
        }

        // Atomic version swap, staging first: write the new version, then
        // remove the replaced version and leave its tombstone, all in this
        // transaction. A failure anywhere rolls the whole swap back, so
        // retrieval never sees a half-replaced document.
        for (int i = 0; i < parts.size(); i++) {
            HeadingChunker.Part part = parts.get(i);
            String partTitle = parts.size() == 1 ? cleanTitle : cleanTitle + " (" + (i + 1) + ")";
            KnowledgeChunkMeta meta = new KnowledgeChunkMeta();
            meta.setContentHash(KnowledgeContentHash.sha256(part.getText()));
            meta.setDocumentHash(documentHash);
            meta.setVersion(Integer.valueOf(version));
            meta.setEffectiveAt(effectiveAt);
            meta.setSectionPath(part.getSectionPath());
            meta.setChunkIndex(Integer.valueOf(i));
            meta.setUploadedBy(owner);
            ragService.ingest(tenant, partTitle, part.getText(), cleanSource, key, cleanTitle, meta);
        }
        if (!replaced.isEmpty()) {
            KnowledgeTombstones.record(knowledgeTombstoneRepository, tenant.getId(), replaced,
                    KnowledgeTombstone.REPLACED, owner, key, documentHash);
            knowledgeChunkRepository.deleteAll(replaced);
            knowledgeChunkRepository.flush();
        }

        // Mark older conflicting chunks in other documents superseded. They
        // stay stored for staff audit but leave retrieval immediately.
        int superseded = 0;
        if (!supersedeIds.isEmpty()) {
            for (int i = 0; i < existing.size(); i++) {
                KnowledgeChunk old = existing.get(i);
                if (old.getId() != null && supersedeIds.contains(old.getId())
                        && old.getSupersededAt() == null) {
                    old.setSupersededAt(effectiveAt);
                    old.setSupersededBy(key);
                    knowledgeChunkRepository.save(old);
                    superseded++;
                }
            }
        }

        List<java.util.Map<String, Object>> conflictViews =
                new ArrayList<java.util.Map<String, Object>>();
        for (int i = 0; i < conflicts.size() && i < 20; i++) {
            conflictViews.add(conflicts.get(i).toMap());
        }
        return new IngestResult(parts.size(), false, replaced.size(),
                new ArrayList<String>(replacedKeys), documentHash, version, effectiveAt, warning,
                conflictViews, superseded);
    }

    /** Bounded newest-first scan for conflict detection; quota keeps this small in practice. */
    private List<KnowledgeChunk> existingChunks(Long tenantId) {
        List<KnowledgeChunk> all = knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        if (all == null) {
            return new ArrayList<KnowledgeChunk>();
        }
        return all.size() > 3000 ? new ArrayList<KnowledgeChunk>(all.subList(0, 3000)) : all;
    }

    /**
     * Old chunks this ingest supersedes. Manual text notes only replace when
     * re-ingested under the same document key, so two separate notes that
     * happen to share a title never delete each other.
     */
    private List<KnowledgeChunk> replaceCandidates(Long tenantId, String source, String title,
                                                   String documentKey) {
        List<KnowledgeChunk> out = new ArrayList<KnowledgeChunk>();
        Set<Long> seen = new LinkedHashSet<Long>();
        String key = documentKey == null ? "" : documentKey.trim();
        if (!key.isEmpty()) {
            addAll(out, seen, knowledgeChunkRepository.findByTenantIdAndDocumentKey(tenantId, key));
        }
        if (!"manual".equalsIgnoreCase(source)) {
            addAll(out, seen, knowledgeChunkRepository
                    .findByTenantIdAndSourceAndDocumentTitle(tenantId, source, title));
        }
        return out;
    }

    private static void addAll(List<KnowledgeChunk> out, Set<Long> seen, List<KnowledgeChunk> rows) {
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            KnowledgeChunk row = rows.get(i);
            if (row.getId() == null || seen.add(row.getId())) {
                out.add(row);
            }
        }
    }

    private int overlappingChunks(Long tenantId, List<HeadingChunker.Part> parts) {
        List<String> hashes = new ArrayList<String>();
        for (int i = 0; i < parts.size(); i++) {
            hashes.add(KnowledgeContentHash.sha256(parts.get(i).getText()));
        }
        List<KnowledgeChunk> existing =
                knowledgeChunkRepository.findByTenantIdAndContentHashIn(tenantId, hashes);
        return existing == null ? 0 : existing.size();
    }

    private static int maxVersion(List<KnowledgeChunk> rows) {
        int max = 1;
        for (int i = 0; i < rows.size(); i++) {
            Integer version = rows.get(i).getVersion();
            if (version != null && version.intValue() > max) {
                max = version.intValue();
            }
        }
        return max;
    }

    private static Instant earliestEffective(List<KnowledgeChunk> rows) {
        Instant best = null;
        for (int i = 0; i < rows.size(); i++) {
            Instant at = rows.get(i).getEffectiveAt() != null
                    ? rows.get(i).getEffectiveAt() : rows.get(i).getCreatedAt();
            if (at != null && (best == null || at.isBefore(best))) {
                best = at;
            }
        }
        return best;
    }

    static List<String> split(String content) {
        List<HeadingChunker.Part> parts = HeadingChunker.chunk(null, content);
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < parts.size(); i++) {
            out.add(parts.get(i).getText());
        }
        return out;
    }
}
