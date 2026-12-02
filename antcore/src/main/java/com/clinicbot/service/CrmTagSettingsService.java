package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Per-company CRM tags. Null JSON on the tenant means the default list. */
@Service
public class CrmTagSettingsService {

    private final TenantService tenantService;
    private final CrmTagger crmTagger;

    public CrmTagSettingsService(TenantService tenantService, CrmTagger crmTagger) {
        this.tenantService = tenantService;
        this.crmTagger = crmTagger;
    }

    public List<CrmTagger.Tag> tags(Tenant tenant) {
        return crmTagger.resolve(tenant == null ? null : tenant.getCrmTagList());
    }

    public List<Map<String, Object>> maps(Tenant tenant) {
        return crmTagger.maps(tags(tenant));
    }

    public List<CrmTagger.Tag> from(List<Map<String, Object>> rows) {
        return crmTagger.from(rows);
    }

    /** Replaces this tenant's list in the given order. An empty list is stored as "[]". */
    @Transactional
    public void save(Tenant tenant, List<CrmTagger.Tag> tags) {
        tenant.setCrmTagList(crmTagger.write(tags));
        tenantService.save(tenant);
    }
}
