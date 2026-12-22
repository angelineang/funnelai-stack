package com.clinicbot.repository;

import com.clinicbot.domain.WaTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WaTemplateRepository extends JpaRepository<WaTemplate, Long> {
    List<WaTemplate> findByTenantIdOrderByNameAsc(Long tenantId);
    Optional<WaTemplate> findByIdAndTenantId(Long id, Long tenantId);
    Optional<WaTemplate> findByTenantIdAndNameAndLanguage(Long tenantId, String name, String language);
}
