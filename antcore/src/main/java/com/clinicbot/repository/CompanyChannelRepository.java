package com.clinicbot.repository;

import com.clinicbot.domain.CompanyChannel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CompanyChannelRepository extends JpaRepository<CompanyChannel, Long> {
    List<CompanyChannel> findByTenantId(Long tenantId);
    Optional<CompanyChannel> findByTenantIdAndPlatform(Long tenantId, String platform);
    List<CompanyChannel> findByPlatform(String platform);
    List<CompanyChannel> findByPlatformAndPageId(String platform, String pageId);
    List<CompanyChannel> findByPlatformAndAccountId(String platform, String accountId);
}
