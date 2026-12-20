package com.clinicbot.repository;

import com.clinicbot.domain.KnowledgeSuggestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeSuggestionRepository extends JpaRepository<KnowledgeSuggestion, Long> {
    Optional<KnowledgeSuggestion> findFirstByTenantIdAndClusterKeyAndStatusOrderByIdDesc(
            Long tenantId, String clusterKey, String status);
    List<KnowledgeSuggestion> findByTenantIdAndStatusOrderByHitCountDescUpdatedAtDesc(Long tenantId, String status);
}
