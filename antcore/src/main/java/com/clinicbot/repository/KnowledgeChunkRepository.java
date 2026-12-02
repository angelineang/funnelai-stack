package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeChunk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeChunkRepository extends JpaRepository<KnowledgeChunk, Long> {
    List<KnowledgeChunk> findByTenantId(Long tenantId);
    long countByTenantId(Long tenantId);
    Optional<KnowledgeChunk> findByIdAndTenantId(Long id, Long tenantId);
}
