package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeTombstone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeTombstoneRepository extends JpaRepository<KnowledgeTombstone, Long> {
    List<KnowledgeTombstone> findByTenantIdOrderByDeletedAtDesc(Long tenantId);
    long countByTenantIdAndDocumentKey(Long tenantId, String documentKey);
}
