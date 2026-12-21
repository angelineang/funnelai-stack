package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {
    /** Text only. The embedding JSON is about 15 KB per chunk and must not be loaded per message. */
    @Query("select c.content from KnowledgeChunk c where c.tenantId = :tenantId")
    List<String> findContentsByTenantId(@Param("tenantId") Long tenantId);
    List<KnowledgeChunk> findByTenantId(Long tenantId);
    List<KnowledgeChunk> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<KnowledgeChunk> findByTenantIdAndDocumentKey(Long tenantId, String documentKey);
    List<KnowledgeChunk> findByTenantIdAndContentIn(Long tenantId, List<String> contents);
    long countByTenantId(Long tenantId);
    Optional<KnowledgeChunk> findByIdAndTenantId(Long id, Long tenantId);
    @Query("select count(c), coalesce(max(c.id),0) from KnowledgeChunk c where c.tenantId = :tenantId")
    List<Object[]> countAndMaxId(@Param("tenantId") Long tenantId);
}
