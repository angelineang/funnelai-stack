package com.clinicbot.repository;

import com.clinicbot.domain.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import javax.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface TenantRepository extends JpaRepository<Tenant, Long> {
    Optional<Tenant> findByWhatsappFrom(String whatsappFrom);
    Optional<Tenant> findByMetaPhoneNumberId(String metaPhoneNumberId);
    Optional<Tenant> findByMetaWabaId(String metaWabaId);
    Optional<Tenant> findByCode(String code);

    /** Serialises slot holds per tenant so capacity checks cannot double-book. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tenant t where t.id = :id")
    Optional<Tenant> findByIdForUpdate(@Param("id") Long id);

    Optional<Tenant> findByCodeIgnoreCase(String code);
    Optional<Tenant> findByStripeCustomerId(String stripeCustomerId);
    Optional<Tenant> findByWidgetKey(String widgetKey);

    List<Tenant> findBySocialCommentAutoReplyTrue();

    List<Tenant> findBySocialAutoPostTrue();

    List<Tenant> findByGscRefreshTokenIsNotNull();

    List<Tenant> findByGbpRefreshTokenIsNotNull();

    List<Tenant> findByGeoAutoEnabledTrue();
}
