package com.clinicbot.repository;

import com.clinicbot.domain.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TenantRepository extends JpaRepository<Tenant, Long> {
    Optional<Tenant> findByWhatsappFrom(String whatsappFrom);
    Optional<Tenant> findByMetaPhoneNumberId(String metaPhoneNumberId);
    Optional<Tenant> findByMetaWabaId(String metaWabaId);
    Optional<Tenant> findByCode(String code);

    Optional<Tenant> findByCodeIgnoreCase(String code);
    Optional<Tenant> findByStripeCustomerId(String stripeCustomerId);
    Optional<Tenant> findByWidgetKey(String widgetKey);

    List<Tenant> findBySocialCommentAutoReplyTrue();

    List<Tenant> findBySocialAutoPostTrue();

    List<Tenant> findByGscRefreshTokenIsNotNull();

    List<Tenant> findByGbpRefreshTokenIsNotNull();

    List<Tenant> findByGeoAutoEnabledTrue();
}
