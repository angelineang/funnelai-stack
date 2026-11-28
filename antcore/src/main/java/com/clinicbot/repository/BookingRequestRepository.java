package com.clinicbot.repository;

import com.clinicbot.domain.BookingRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, Long> {
    Optional<BookingRequest> findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
    List<BookingRequest> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
