package com.clinicbot.repository;

import com.clinicbot.domain.ExpertProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpertProfileRepository extends JpaRepository<ExpertProfile, Long> {
    Optional<ExpertProfile> findByEmailIgnoreCase(String email);
    Optional<ExpertProfile> findBySessionToken(String sessionToken);
    Optional<ExpertProfile> findByVerifyTokenHash(String verifyTokenHash);
    List<ExpertProfile> findByStatusAndEmailVerifiedTrueOrderByCreatedAtAsc(String status);
    List<ExpertProfile> findAllByOrderByCreatedAtDesc();
    long countByStatus(String status);
}
