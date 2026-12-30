package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeTombstone;
import com.clinicbot.repository.KnowledgeTombstoneRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds and stores tombstones for deleted/replaced knowledge (Stage B).
 * One tombstone per removed document (grouped by document key); loose legacy
 * chunks without a key get one tombstone each. Saving is null-safe so unit
 * tests and older wiring without the repository keep working, but in the
 * running app the repository is always present.
 */
public final class KnowledgeTombstones {

    private KnowledgeTombstones() {
    }

    /** Groups removed chunks into tombstones and saves them when a repository is wired. */
    public static List<KnowledgeTombstone> record(KnowledgeTombstoneRepository repository,
                                                  Long tenantId, List<KnowledgeChunk> removed,
                                                  String reason, String actor,
                                                  String supersededByKey, String supersededByHash) {
        List<KnowledgeTombstone> stones = build(tenantId, removed, reason, actor,
                supersededByKey, supersededByHash);
        if (repository != null && !stones.isEmpty()) {
            repository.saveAll(stones);
        }
        return stones;
    }

    public static List<KnowledgeTombstone> build(Long tenantId, List<KnowledgeChunk> removed,
                                                 String reason, String actor,
                                                 String supersededByKey, String supersededByHash) {
        Map<String, KnowledgeTombstone> byKey = new LinkedHashMap<String, KnowledgeTombstone>();
        List<KnowledgeTombstone> out = new ArrayList<KnowledgeTombstone>();
        if (removed == null) {
            return out;
        }
        Instant now = Instant.now();
        for (int i = 0; i < removed.size(); i++) {
            KnowledgeChunk chunk = removed.get(i);
            if (chunk == null) {
                continue;
            }
            String key = chunk.getDocumentKey() == null ? "" : chunk.getDocumentKey().trim();
            KnowledgeTombstone stone = key.isEmpty() ? null : byKey.get(key);
            if (stone == null) {
                stone = new KnowledgeTombstone();
                stone.setTenantId(tenantId);
                stone.setBranchId(chunk.getBranchId());
                stone.setDocumentKey(key.isEmpty() ? null : clip(key, 64));
                stone.setDocumentHash(clip(chunk.getDocumentHash(), 64));
                String title = chunk.getDocumentTitle() == null || chunk.getDocumentTitle().trim().isEmpty()
                        ? chunk.getTitle() : chunk.getDocumentTitle();
                stone.setTitle(clip(title, 255));
                stone.setSource(clip(chunk.getSource(), 255));
                stone.setVersion(chunk.getVersion());
                stone.setChunksRemoved(Integer.valueOf(0));
                stone.setReason(reason == null ? KnowledgeTombstone.DELETED : reason);
                stone.setActor(clip(actor, 255));
                stone.setSupersededByKey(clip(supersededByKey, 64));
                stone.setSupersededByHash(clip(supersededByHash, 64));
                stone.setDeletedAt(now);
                out.add(stone);
                if (!key.isEmpty()) {
                    byKey.put(key, stone);
                }
            }
            stone.setChunksRemoved(Integer.valueOf(
                    (stone.getChunksRemoved() == null ? 0 : stone.getChunksRemoved().intValue()) + 1));
            if (chunk.getVersion() != null
                    && (stone.getVersion() == null
                    || chunk.getVersion().intValue() > stone.getVersion().intValue())) {
                stone.setVersion(chunk.getVersion());
            }
            if (stone.getDocumentHash() == null && chunk.getDocumentHash() != null) {
                stone.setDocumentHash(clip(chunk.getDocumentHash(), 64));
            }
        }
        return out;
    }

    /** Staff-facing view of one tombstone for the Train bot audit list. */
    public static Map<String, Object> view(KnowledgeTombstone stone) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", stone.getId());
        row.put("documentKey", stone.getDocumentKey());
        row.put("documentHash", stone.getDocumentHash());
        row.put("title", stone.getTitle());
        row.put("source", stone.getSource());
        row.put("version", stone.getVersion());
        row.put("chunksRemoved", stone.getChunksRemoved());
        row.put("reason", stone.getReason());
        row.put("actor", stone.getActor());
        row.put("supersededByKey", stone.getSupersededByKey());
        row.put("deletedAt", stone.getDeletedAt() == null ? null : stone.getDeletedAt().toString());
        return row;
    }

    private static String clip(String value, int max) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
