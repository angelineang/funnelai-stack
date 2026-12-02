package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CrmTagSettingsService;
import com.clinicbot.service.TenantService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/settings/tags")
public class CrmTagSettingsController {

    private final TenantService tenantService;
    private final CrmTagSettingsService crmTagSettingsService;

    public CrmTagSettingsController(TenantService tenantService, CrmTagSettingsService crmTagSettingsService) {
        this.tenantService = tenantService;
        this.crmTagSettingsService = crmTagSettingsService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> get(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tags", crmTagSettingsService.maps(tenant));
        return out;
    }

    @PutMapping("/{tenantCode}")
    @SuppressWarnings("unchecked")
    public Map<String, Object> save(@PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        if (body == null || !body.containsKey("tags")) {
            throw new IllegalArgumentException("tags is required");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        List<Map<String, Object>> tags = (List<Map<String, Object>>) body.get("tags");
        crmTagSettingsService.save(tenant, crmTagSettingsService.from(tags));
        return get(tenantCode);
    }
}
