package com.clinicbot.repository;

import com.clinicbot.domain.TelemetryLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TelemetryLogRepository extends JpaRepository<TelemetryLog, Long> {

    List<TelemetryLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    List<TelemetryLog> findByTenantCodeIgnoreCaseOrderByCreatedAtDesc(String tenantCode, Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE "
            + "(t.tenantId = :tenantId OR (:tenantCode <> '' AND LOWER(t.tenantCode) = LOWER(:tenantCode))) "
            + "AND (:category = '' OR LOWER(t.category) = LOWER(:category) OR (:category = 'RQI' AND LOWER(t.category) = 'api_req') OR (:category = 'RPO' AND LOWER(t.category) = 'api_res')) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredForTenant(@Param("tenantId") Long tenantId,
                                             @Param("tenantCode") String tenantCode,
                                             @Param("category") String category,
                                             @Param("module") String module,
                                             Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE t.tenantId = :tenantId "
            + "AND (:category = '' OR LOWER(t.category) = LOWER(:category) OR (:category = 'RQI' AND LOWER(t.category) = 'api_req') OR (:category = 'RPO' AND LOWER(t.category) = 'api_res')) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredByTenantId(@Param("tenantId") Long tenantId,
                                              @Param("category") String category,
                                              @Param("module") String module,
                                              Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE LOWER(t.tenantCode) = LOWER(:tenantCode) "
            + "AND (:category = '' OR LOWER(t.category) = LOWER(:category) OR (:category = 'RQI' AND LOWER(t.category) = 'api_req') OR (:category = 'RPO' AND LOWER(t.category) = 'api_res')) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredByTenantCode(@Param("tenantCode") String tenantCode,
                                                @Param("category") String category,
                                                @Param("module") String module,
                                                Pageable pageable);

    /** Superuser feed: optional company filter matches tenant_code (contains, case-insensitive). */
    @Query("SELECT t FROM TelemetryLog t WHERE "
            + "(:company = '' OR (t.tenantCode IS NOT NULL AND LOWER(t.tenantCode) LIKE LOWER(CONCAT('%', :company, '%')))) "
            + "AND (:category = '' OR LOWER(t.category) = LOWER(:category) OR (:category = 'RQI' AND LOWER(t.category) = 'api_req') OR (:category = 'RPO' AND LOWER(t.category) = 'api_res')) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredAll(@Param("company") String company,
                                       @Param("category") String category,
                                       @Param("module") String module,
                                       Pageable pageable);
}
