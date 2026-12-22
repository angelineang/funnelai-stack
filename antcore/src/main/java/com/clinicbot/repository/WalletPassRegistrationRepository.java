package com.clinicbot.repository;

import com.clinicbot.domain.WalletPassRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WalletPassRegistrationRepository extends JpaRepository<WalletPassRegistration, Long> {
    List<WalletPassRegistration> findBySerialNumber(String serialNumber);
    Optional<WalletPassRegistration> findBySerialNumberAndDeviceLibraryIdentifier(
            String serialNumber, String deviceLibraryIdentifier);
    List<WalletPassRegistration> findByTenantIdAndWaUserAndProgramId(
            Long tenantId, String waUser, String programId);
    List<WalletPassRegistration> findByDeviceLibraryIdentifierAndPassTypeId(
            String deviceLibraryIdentifier, String passTypeId);
}
