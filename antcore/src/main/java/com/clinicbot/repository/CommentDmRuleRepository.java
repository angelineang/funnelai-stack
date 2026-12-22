package com.clinicbot.repository;

import com.clinicbot.domain.CommentDmRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CommentDmRuleRepository extends JpaRepository<CommentDmRule, Long> {
    List<CommentDmRule> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<CommentDmRule> findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(Long tenantId);
    Optional<CommentDmRule> findByIdAndTenantId(Long id, Long tenantId);
    long countByEnabledTrue();
    List<CommentDmRule> findByEnabledTrue();
}
