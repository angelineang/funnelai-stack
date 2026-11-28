package com.clinicbot.repository;

import com.clinicbot.domain.QaCacheEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QaCacheEntryRepository extends JpaRepository<QaCacheEntry, Long> {
    List<QaCacheEntry> findByTenantId(Long tenantId);

    @Modifying
    @Query("delete from QaCacheEntry q where q.tenantId = :tenantId")
    int deleteByTenant(@Param("tenantId") Long tenantId);
}
