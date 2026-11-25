package com.clinicbot.repository;

import com.clinicbot.domain.QaCacheEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QaCacheEntryRepository extends JpaRepository<QaCacheEntry, Long> {
    List<QaCacheEntry> findByTenantId(Long tenantId);
}
