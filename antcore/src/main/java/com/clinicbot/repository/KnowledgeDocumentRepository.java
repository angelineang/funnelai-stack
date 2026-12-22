package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, Long> {
    List<KnowledgeDocument> findByTenantId(Long tenantId);
    long countByTenantId(Long tenantId);
    List<KnowledgeDocument> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<KnowledgeDocument> findByTenantIdAndDocumentKey(Long tenantId, String documentKey);
}
