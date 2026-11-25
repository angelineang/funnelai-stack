package com.clinicbot.repository;

import com.clinicbot.domain.Unanswered;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UnansweredRepository extends JpaRepository<Unanswered, Long> {
    Optional<Unanswered> findByTenantIdAndQuestionIgnoreCase(Long tenantId, String question);
    List<Unanswered> findByTenantIdOrderByHitCountDesc(Long tenantId);
}
