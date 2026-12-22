package com.clinicbot.repository;

import com.clinicbot.domain.PushPreference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PushPreferenceRepository extends JpaRepository<PushPreference, Long> {
    Optional<PushPreference> findByUserId(Long userId);
    List<PushPreference> findByTenantId(Long tenantId);
}
