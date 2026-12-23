package com.clinicbot.repository;

import com.clinicbot.domain.BookingRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRequestRepository extends JpaRepository<BookingRequest, Long> {
    long countByTenantIdAndStatusAndWaUserIn(Long tenantId, String status, Collection<String> waUsers);
    /** Bookings belonging to captured leads (Comment-to-DM attribution). */
    long countByTenantIdAndLeadIdInAndStatusNotIn(Long tenantId, Collection<Long> leadIds,
                                                  Collection<String> statuses);
    long countByTenantIdAndStatusAndPhoneIn(Long tenantId, String status, Collection<String> phones);
    Optional<BookingRequest> findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
    List<BookingRequest> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<BookingRequest> findByTenantIdAndWaUserInAndCreatedAtAfter(Long tenantId, java.util.Collection<String> waUsers, java.time.Instant after);
    List<BookingRequest> findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc(
            Long tenantId, String waUser, Collection<String> statuses);
    List<BookingRequest> findByStatusInOrderByCreatedAtAsc(Collection<String> statuses);
    List<BookingRequest> findByTenantIdAndStatusInOrderByCreatedAtAsc(
            Long tenantId, Collection<String> statuses);
    List<BookingRequest> findByStatusAndRemindedAtIsNullAndSlotStartAfterAndSlotStartLessThanEqual(
            String status, Instant after, Instant untilInclusive);
    List<BookingRequest> findByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
            Long tenantId, String status, Instant fromInclusive, Instant toExclusive);
    long countByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
            Long tenantId, String status, Instant fromInclusive, Instant toExclusive);
    long countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(Long tenantId, String status, Instant from);
    long countByTenantIdAndStatus(Long tenantId, String status);
    List<BookingRequest> findByStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(String status, Instant from);
    List<BookingRequest> findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
            Long tenantId, Collection<String> statuses, Instant from, Instant to);
}
