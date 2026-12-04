package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {
    List<KnowledgeChunk> findByTenantId(Long tenantId);
    List<KnowledgeChunk> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<KnowledgeChunk> findByTenantIdAndDocumentKey(Long tenantId, String documentKey);
    long countByTenantId(Long tenantId);
    Optional<KnowledgeChunk> findByIdAndTenantId(Long id, Long tenantId);
}
