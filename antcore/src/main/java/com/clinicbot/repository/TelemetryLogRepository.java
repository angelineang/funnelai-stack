package com.clinicbot.repository;

import com.clinicbot.domain.TelemetryLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface TelemetryLogRepository extends JpaRepository<TelemetryLog, Long> {

    List<TelemetryLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    List<TelemetryLog> findByTenantCodeIgnoreCaseOrderByCreatedAtDesc(String tenantCode, Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE "
            + "(t.tenantId = :tenantId OR (:tenantCode <> '' AND LOWER(t.tenantCode) = LOWER(:tenantCode))) "
            + "AND (:category = '' OR (LOWER(:category) = 'rqi' AND LOWER(t.category) IN ('rqi', 'api_req') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'rpo' AND LOWER(t.category) IN ('rpo', 'api_res') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'http_req' AND (LOWER(t.category) = 'http_req' OR (LOWER(t.category) IN ('rqi', 'api_req') AND t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%'))) OR (LOWER(:category) = 'http_res' AND (LOWER(t.category) = 'http_res' OR (LOWER(t.category) IN ('rpo', 'api_res') AND ((t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%') OR LOWER(t.httpMethod) = 'out')))) OR (LOWER(:category) NOT IN ('rqi', 'rpo', 'http_req', 'http_res') AND LOWER(t.category) = LOWER(:category))) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredForTenant(@Param("tenantId") Long tenantId,
                                             @Param("tenantCode") String tenantCode,
                                             @Param("category") String category,
                                             @Param("module") String module,
                                             Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE t.tenantId = :tenantId "
            + "AND (:category = '' OR (LOWER(:category) = 'rqi' AND LOWER(t.category) IN ('rqi', 'api_req') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'rpo' AND LOWER(t.category) IN ('rpo', 'api_res') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'http_req' AND (LOWER(t.category) = 'http_req' OR (LOWER(t.category) IN ('rqi', 'api_req') AND t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%'))) OR (LOWER(:category) = 'http_res' AND (LOWER(t.category) = 'http_res' OR (LOWER(t.category) IN ('rpo', 'api_res') AND ((t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%') OR LOWER(t.httpMethod) = 'out')))) OR (LOWER(:category) NOT IN ('rqi', 'rpo', 'http_req', 'http_res') AND LOWER(t.category) = LOWER(:category))) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredByTenantId(@Param("tenantId") Long tenantId,
                                              @Param("category") String category,
                                              @Param("module") String module,
                                              Pageable pageable);

    @Query("SELECT t FROM TelemetryLog t WHERE LOWER(t.tenantCode) = LOWER(:tenantCode) "
            + "AND (:category = '' OR (LOWER(:category) = 'rqi' AND LOWER(t.category) IN ('rqi', 'api_req') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'rpo' AND LOWER(t.category) IN ('rpo', 'api_res') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'http_req' AND (LOWER(t.category) = 'http_req' OR (LOWER(t.category) IN ('rqi', 'api_req') AND t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%'))) OR (LOWER(:category) = 'http_res' AND (LOWER(t.category) = 'http_res' OR (LOWER(t.category) IN ('rpo', 'api_res') AND ((t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%') OR LOWER(t.httpMethod) = 'out')))) OR (LOWER(:category) NOT IN ('rqi', 'rpo', 'http_req', 'http_res') AND LOWER(t.category) = LOWER(:category))) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredByTenantCode(@Param("tenantCode") String tenantCode,
                                                @Param("category") String category,
                                                @Param("module") String module,
                                                Pageable pageable);

    /** Superuser feed: optional company filter matches tenant_code (contains, case-insensitive). */
    @Query("SELECT t FROM TelemetryLog t WHERE "
            + "(:company = '' OR (t.tenantCode IS NOT NULL AND LOWER(t.tenantCode) LIKE LOWER(CONCAT('%', :company, '%')))) "
            + "AND (:category = '' OR (LOWER(:category) = 'rqi' AND LOWER(t.category) IN ('rqi', 'api_req') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'rpo' AND LOWER(t.category) IN ('rpo', 'api_res') AND (t.resource IS NULL OR LOWER(t.resource) NOT LIKE 'http%') AND (t.httpMethod IS NULL OR LOWER(t.httpMethod) <> 'out')) OR (LOWER(:category) = 'http_req' AND (LOWER(t.category) = 'http_req' OR (LOWER(t.category) IN ('rqi', 'api_req') AND t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%'))) OR (LOWER(:category) = 'http_res' AND (LOWER(t.category) = 'http_res' OR (LOWER(t.category) IN ('rpo', 'api_res') AND ((t.resource IS NOT NULL AND LOWER(t.resource) LIKE 'http%') OR LOWER(t.httpMethod) = 'out')))) OR (LOWER(:category) NOT IN ('rqi', 'rpo', 'http_req', 'http_res') AND LOWER(t.category) = LOWER(:category))) "
            + "AND (:module = '' OR LOWER(t.module) = LOWER(:module)) "
            + "AND (:username = '' OR (t.actor IS NOT NULL AND LOWER(t.actor) LIKE LOWER(CONCAT('%', :username, '%')))) "
            + "AND t.createdAt >= :fromAt AND t.createdAt <= :toAt "
            + "ORDER BY t.createdAt DESC")
    List<TelemetryLog> findFilteredAll(@Param("company") String company,
                                       @Param("category") String category,
                                       @Param("module") String module,
                                       @Param("username") String username,
                                       @Param("fromAt") Instant fromAt,
                                       @Param("toAt") Instant toAt,
                                       Pageable pageable);
}
