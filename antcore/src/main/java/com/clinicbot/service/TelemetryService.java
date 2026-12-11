package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.TelemetryLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TelemetryLogRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class TelemetryService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryService.class);

    public static final String CONFIG = "CONFIG";
    public static final String EVENT = "EVENT";

    private static final int MAX_DETAIL = 4000;
    private static final Pattern TENANT_IN_PATH = Pattern.compile(
            "/(?:settings/[^/]+|engine|channels|child|inbox|leads|knowledge|promotions|promo-schedules|routing|admin)/([^/]+)",
            Pattern.CASE_INSENSITIVE);

    private final TelemetryLogRepository telemetryLogRepository;
    private final TenantRepository tenantRepository;
    private final PortalAuthService portalAuthService;

    public TelemetryService(TelemetryLogRepository telemetryLogRepository,
                            TenantRepository tenantRepository,
                            PortalAuthService portalAuthService) {
        this.telemetryLogRepository = telemetryLogRepository;
        this.tenantRepository = tenantRepository;
        this.portalAuthService = portalAuthService;
    }

    /** Persist one telemetry row in its own transaction so a log failure never rolls back the business call. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String category, String httpMethod, String path, String rawDetail,
                       int statusCode, String authorization) {
        try {
            TelemetryLog row = new TelemetryLog();
            row.setCategory(category == null ? CONFIG : category);
            row.setHttpMethod(httpMethod == null ? "" : httpMethod.toUpperCase(Locale.ROOT));
            row.setResource(clip(path, 512));
            row.setAction(clip(row.getHttpMethod() + " " + shortPath(path), 64));
            row.setDetail(redact(rawDetail));
            row.setStatusCode(Integer.valueOf(statusCode));

            PortalUser actor = portalAuthService.findSessionUser(authorization);
            if (actor != null) {
                row.setActor(actorLabel(actor));
                if (actor.getTenant() != null) {
                    row.setTenantId(actor.getTenant().getId());
                    row.setTenantCode(actor.getTenant().getCode());
                }
            }
            String pathTenant = tenantCodeFromPath(path);
            if (pathTenant != null) {
                row.setTenantCode(pathTenant);
                Tenant tenant = tenantRepository.findByCodeIgnoreCase(pathTenant).orElse(null);
                if (tenant != null) {
                    row.setTenantId(tenant.getId());
                }
            }
            if (row.getActor() == null || row.getActor().isEmpty()) {
                row.setActor("system");
            }
            telemetryLogRepository.save(row);
        } catch (RuntimeException ex) {
            log.warn("Telemetry write failed: {}", ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForTenant(Tenant tenant, int limit) {
        int size = limit <= 0 ? 100 : Math.min(limit, 500);
        List<TelemetryLog> rows;
        if (tenant.getId() != null) {
            rows = telemetryLogRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId(), PageRequest.of(0, size));
        } else {
            rows = telemetryLogRepository.findByTenantCodeIgnoreCaseOrderByCreatedAtDesc(
                    tenant.getCode(), PageRequest.of(0, size));
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < rows.size(); i++) {
            out.add(toMap(rows.get(i)));
        }
        return out;
    }

    public static Map<String, Object> toMap(TelemetryLog row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("tenantCode", row.getTenantCode());
        m.put("actor", row.getActor());
        m.put("category", row.getCategory());
        m.put("action", row.getAction());
        m.put("resource", row.getResource());
        m.put("httpMethod", row.getHttpMethod());
        m.put("detail", row.getDetail());
        m.put("statusCode", row.getStatusCode());
        m.put("createdAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
        return m;
    }

    /** True when this mutating API call should be stored as a settings/config or portal event. */
    public static String classify(String method, String path) {
        if (path == null || method == null) {
            return null;
        }
        String m = method.toUpperCase(Locale.ROOT);
        if ("GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m)) {
            return null;
        }
        String p = path.toLowerCase(Locale.ROOT);
        if (!p.startsWith("/api/")) {
            return null;
        }
        if (p.startsWith("/api/auth/login") || p.startsWith("/api/auth/touch") || p.startsWith("/api/auth/logout")
                || p.startsWith("/api/telemetry") || p.startsWith("/api/ask")
                || p.startsWith("/webhooks") || p.contains("/billing/webhook")
                || p.contains("/suggest")) {
            return null;
        }
        // Funnel convert/aware are events; template/strategy are config.
        if (p.contains("/funnel/") && (p.endsWith("/aware") || p.endsWith("/convert"))) {
            return EVENT;
        }
        if (isConfigPath(p)) {
            return CONFIG;
        }
        if (isEventPath(p)) {
            return EVENT;
        }
        return null;
    }

    private static boolean isConfigPath(String p) {
        return p.startsWith("/api/settings/")
                || p.startsWith("/api/engine/")
                || p.startsWith("/api/admin/")
                || p.startsWith("/api/channels/")
                || p.startsWith("/api/routing")
                || p.startsWith("/api/ingest")
                || p.contains("/agents")
                || p.startsWith("/api/child/")
                || p.contains("/promotions/")
                || p.contains("/promo-schedules/")
                || p.contains("/knowledge/")
                || p.contains("/funnel/")
                || p.startsWith("/api/auth/logo")
                || p.startsWith("/api/tenants")
                || p.contains("/social/schedule")
                || p.contains("/platform");
    }

    private static boolean isEventPath(String p) {
        return p.contains("/handover")
                || p.contains("/rate")
                || p.contains("/inbox/") && p.endsWith("/reply")
                || p.contains("/inbox/") && p.endsWith("/agent")
                || p.contains("/booking")
                || p.contains("/social/reply")
                || p.contains("/social/") && p.endsWith("/publish");
    }

    static String redact(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String text = raw.length() > MAX_DETAIL ? raw.substring(0, MAX_DETAIL) + "…" : raw;
        String[] secrets = {
                "password", "passwordHash", "apiKey", "api_key", "secret", "token", "accessToken",
                "access_token", "refreshToken", "authorization", "stripe", "webhookSecret"
        };
        for (int i = 0; i < secrets.length; i++) {
            String key = secrets[i];
            text = text.replaceAll("(?i)(\"" + Pattern.quote(key) + "\"\\s*:\\s*\")([^\"]*)(\")", "$1***$3");
            text = text.replaceAll("(?i)(" + Pattern.quote(key) + "\\s*=\\s*)([^&\\s]+)", "$1***");
        }
        return text;
    }

    private static String tenantCodeFromPath(String path) {
        if (path == null) {
            return null;
        }
        Matcher m = TENANT_IN_PATH.matcher(path);
        if (m.find()) {
            return m.group(1);
        }
        // /api/leads/{tenant}/{waUser}/...
        Matcher leads = Pattern.compile("/api/leads/([^/]+)/", Pattern.CASE_INSENSITIVE).matcher(path);
        if (leads.find()) {
            return leads.group(1);
        }
        Matcher child = Pattern.compile("/api/child/([^/]+)", Pattern.CASE_INSENSITIVE).matcher(path);
        if (child.find()) {
            return child.group(1);
        }
        return null;
    }

    private static String shortPath(String path) {
        if (path == null) {
            return "";
        }
        return path.length() > 48 ? path.substring(0, 48) : path;
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String actorLabel(PortalUser user) {
        if (user.getEmail() != null && !user.getEmail().trim().isEmpty()) {
            return user.getEmail().trim();
        }
        if (user.getUsername() != null && !user.getUsername().trim().isEmpty()) {
            return user.getUsername().trim();
        }
        return "user#" + user.getId();
    }
}
