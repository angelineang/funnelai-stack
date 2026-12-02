package com.clinicbot.repository;

import com.clinicbot.domain.PromoSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromoScheduleRepository extends JpaRepository<PromoSchedule, Long> {
    List<PromoSchedule> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<PromoSchedule> findByIdAndTenantId(Long id, Long tenantId);
    List<PromoSchedule> findByEnabledTrue();
}
