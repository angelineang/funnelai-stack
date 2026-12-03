package com.clinicbot.controller;

import com.clinicbot.domain.PromoSchedule;
import com.clinicbot.domain.PromoScheduleMode;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PromoPushPlanner;
import com.clinicbot.service.PromoScheduleService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class PromoScheduleController {

    private final PortalAuthService portalAuthService;
    private final PromoScheduleService promoScheduleService;
    private final PromotionRepository promotionRepository;

    public PromoScheduleController(PortalAuthService portalAuthService,
                                   PromoScheduleService promoScheduleService,
                                   PromotionRepository promotionRepository) {
        this.portalAuthService = portalAuthService;
        this.promoScheduleService = promoScheduleService;
        this.promotionRepository = promotionRepository;
    }

    @GetMapping("/promo-schedules/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<Long, String> titles = titles(tenant.getId());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<PromoSchedule> schedules = promoScheduleService.list(tenant);
        for (int i = 0; i < schedules.size(); i++) {
            rows.add(view(schedules.get(i), titles));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("schedules", rows);
        return out;
    }

    /** Body: promotionId, mode (monthly | every-n-days | once | interest), dayOfMonth, intervalDays, runOn, enabled. */
    @PostMapping("/promo-schedules/{tenantCode}")
    public Map<String, Object> create(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        PromoSchedule saved = promoScheduleService.create(
                tenant,
                longValue(body.get("promotionId")),
                PromoPushPlanner.parseMode(text(body.get("mode"))),
                intValue(body.get("dayOfMonth")),
                intValue(body.get("intervalDays")),
                date(text(body.get("runOn"))),
                enabled(body.get("enabled"), true));
        return view(saved, titles(tenant.getId()));
    }

    @PatchMapping("/promo-schedules/{tenantCode}/{id}")
    public Map<String, Object> update(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode, @PathVariable Long id,
                                      @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Long promotionId = body.containsKey("promotionId") ? longValue(body.get("promotionId")) : null;
        PromoScheduleMode mode = body.containsKey("mode") ? PromoPushPlanner.parseMode(text(body.get("mode"))) : null;
        Integer day = body.containsKey("dayOfMonth") ? intValue(body.get("dayOfMonth")) : null;
        Integer interval = body.containsKey("intervalDays") ? intValue(body.get("intervalDays")) : null;
        LocalDate runOn = body.containsKey("runOn") ? date(text(body.get("runOn"))) : null;
        Boolean on = body.containsKey("enabled") ? Boolean.valueOf(enabled(body.get("enabled"), true)) : null;
        PromoSchedule saved = promoScheduleService.update(tenant, id, promotionId, mode, day, interval, runOn, on);
        return view(saved, titles(tenant.getId()));
    }

    @DeleteMapping("/promo-schedules/{tenantCode}/{id}")
    public Map<String, Object> delete(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        promoScheduleService.delete(tenant, id);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "deleted");
        return out;
    }

    private Map<Long, String> titles(Long tenantId) {
        Map<Long, String> titles = new LinkedHashMap<Long, String>();
        List<Promotion> promos = promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        for (int i = 0; i < promos.size(); i++) {
            Promotion promo = promos.get(i);
            titles.put(promo.getId(), promo.getTitle());
        }
        return titles;
    }

    private static Map<String, Object> view(PromoSchedule row, Map<Long, String> titles) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", row.getId());
        out.put("promotionId", row.getPromotionId());
        out.put("promotionTitle", titles.get(row.getPromotionId()));
        out.put("mode", PromoPushPlanner.modeApi(row.getMode()));
        out.put("dayOfMonth", row.getDayOfMonth());
        out.put("intervalDays", row.getIntervalDays());
        out.put("runOn", row.getRunOn());
        out.put("enabled", row.isEnabled());
        out.put("lastRunAt", row.getLastRunAt());
        return out;
    }

    private static boolean enabled(Object value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty() || "null".equals(s)) {
            return null;
        }
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Promotion is required");
        }
    }

    private static Integer intValue(Object value) {
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        if (s.isEmpty() || "null".equals(s)) {
            return null;
        }
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("A whole number is required");
        }
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() || "null".equals(s) ? null : s;
    }

    private static LocalDate date(String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Dates must be yyyy-mm-dd");
        }
    }
}
