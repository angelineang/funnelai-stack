package com.clinicbot.repository;

import com.clinicbot.domain.PromoSend;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromoSendRepository extends JpaRepository<PromoSend, Long> {
    Optional<PromoSend> findByScheduleIdAndLeadId(Long scheduleId, Long leadId);
    List<PromoSend> findByTenantIdAndPromotionIdAndLeadId(Long tenantId, Long promotionId, Long leadId);
    void deleteByScheduleIdAndTenantId(Long scheduleId, Long tenantId);
}
