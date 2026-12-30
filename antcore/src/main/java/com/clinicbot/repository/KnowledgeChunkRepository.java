package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {
    /** Text only. The embedding JSON is about 15 KB per chunk and must not be loaded per message. */
    @Query("select c.content from KnowledgeChunk c where c.tenantId = :tenantId and c.supersededAt is null")
    List<String> findContentsByTenantId(@Param("tenantId") Long tenantId);
    List<KnowledgeChunk> findByTenantId(Long tenantId);
    List<KnowledgeChunk> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<KnowledgeChunk> findByTenantIdAndDocumentKey(Long tenantId, String documentKey);
    List<KnowledgeChunk> findByTenantIdAndContentIn(Long tenantId, List<String> contents);
    long countByTenantId(Long tenantId);
    /** Identical-document lookup for ingest dedupe (same tenant + document hash). */
    List<KnowledgeChunk> findByTenantIdAndDocumentHash(Long tenantId, String documentHash);
    /** Partial-overlap lookup: chunks whose exact text already exists for this tenant. */
    List<KnowledgeChunk> findByTenantIdAndContentHashIn(Long tenantId, List<String> contentHashes);
    /** Replace identity for re-uploaded files: same tenant, file name and title. */
    List<KnowledgeChunk> findByTenantIdAndSourceAndDocumentTitle(Long tenantId, String source, String documentTitle);
    /** Keyword corpus for one branch: branch chunks plus company-wide (null branch) chunks. */
    @Query("select c.content from KnowledgeChunk c where c.tenantId = :tenantId "
            + "and c.supersededAt is null and (c.branchId is null or c.branchId = :branchId)")
    List<String> findContentsByTenantIdForBranch(@Param("tenantId") Long tenantId,
                                                 @Param("branchId") Long branchId);
    Optional<KnowledgeChunk> findByIdAndTenantId(Long id, Long tenantId);
    /** Delete verification: must be 0 after a document delete/replace swap. */
    long countByTenantIdAndDocumentKey(Long tenantId, String documentKey);
    @Query("select count(c), coalesce(max(c.id),0) from KnowledgeChunk c where c.tenantId = :tenantId")
    List<Object[]> countAndMaxId(@Param("tenantId") Long tenantId);
}
