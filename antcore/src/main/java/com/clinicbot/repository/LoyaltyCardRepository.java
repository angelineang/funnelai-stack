package com.clinicbot.repository;

import com.clinicbot.domain.LoyaltyCard;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LoyaltyCardRepository extends JpaRepository<LoyaltyCard, Long> {
    Optional<LoyaltyCard> findByTenantIdAndWaUserAndProgramIdAndYearMonth(
            Long tenantId, String waUser, String programId, String yearMonth);

    List<LoyaltyCard> findByTenantIdAndWaUserOrderByIdAsc(Long tenantId, String waUser);

    List<LoyaltyCard> findByTenantIdOrderByIdDesc(Long tenantId);

    List<LoyaltyCard> findByTenantIdAndWaUserIn(Long tenantId, java.util.Collection<String> waUsers);
}
