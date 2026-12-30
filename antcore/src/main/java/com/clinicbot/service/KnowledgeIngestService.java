package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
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

        IngestResult(int chunks, boolean duplicate, int replacedChunks,
                     List<String> replacedDocumentKeys, String documentHash, int version,
                     Instant effectiveAt, String warning) {
            this.chunks = chunks;
            this.duplicate = duplicate;
            this.replacedChunks = replacedChunks;
            this.replacedDocumentKeys = replacedDocumentKeys;
            this.documentHash = documentHash;
            this.version = version;
            this.effectiveAt = effectiveAt;
            this.warning = warning;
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

        Set<String> replacedKeys = new LinkedHashSet<String>();
        for (int i = 0; i < replaced.size(); i++) {
            String key = replaced.get(i).getDocumentKey();
            if (key != null && !key.trim().isEmpty()) {
                replacedKeys.add(key.trim());
            }
        }
        if (!replaced.isEmpty()) {
            knowledgeChunkRepository.deleteAll(replaced);
            knowledgeChunkRepository.flush();
        }

        String key = documentKey == null ? "" : documentKey.trim();
        if (key.isEmpty()) {
            key = UUID.randomUUID().toString();
        } else if (key.length() > 64) {
            key = key.substring(0, 64);
        }
        Instant effectiveAt = Instant.now();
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
        return new IngestResult(parts.size(), false, replaced.size(),
                new ArrayList<String>(replacedKeys), documentHash, version, effectiveAt, warning);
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
