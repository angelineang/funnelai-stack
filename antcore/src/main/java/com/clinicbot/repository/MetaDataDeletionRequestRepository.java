package com.clinicbot.repository;

import com.clinicbot.domain.MetaDataDeletionRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MetaDataDeletionRequestRepository extends JpaRepository<MetaDataDeletionRequest, Long> {
    Optional<MetaDataDeletionRequest> findByConfirmationCode(String confirmationCode);
}
