package com.clinicbot.repository;

import com.clinicbot.domain.WalletRedeemCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WalletRedeemCodeRepository extends JpaRepository<WalletRedeemCode, Long> {
    Optional<WalletRedeemCode> findByCodeHash(String codeHash);
    List<WalletRedeemCode> findByTenantIdAndWaUserAndProgramIdOrderByIdDesc(
            Long tenantId, String waUser, String programId);
}
