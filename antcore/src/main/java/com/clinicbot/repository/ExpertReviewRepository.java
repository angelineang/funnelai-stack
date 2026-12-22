package com.clinicbot.repository;

import com.clinicbot.domain.ExpertReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpertReviewRepository extends JpaRepository<ExpertReview, Long> {
    Optional<ExpertReview> findByJobId(Long jobId);
    List<ExpertReview> findByExpertIdAndVisibleTrueOrderByCreatedAtDesc(Long expertId);
}
