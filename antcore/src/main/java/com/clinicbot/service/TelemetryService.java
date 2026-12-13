package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.TelemetryLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TelemetryLogRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
    public static final String OUTBOUND = "OUTBOUND";
    public static final String INBOUND = "INBOUND";

    public static final String MODULE_SETTINGS = "settings";
    public static final String MODULE_CHANNEL = "channel";
    public static final String MODULE_SOCIAL = "social";
    public static final String MODULE_WHATSAPP = "whatsapp";
    public static final String MODULE_MESSENGER = "messenger";
    public static final String MODULE_TELEGRAM = "telegram";
    public static final String MODULE_INBOX = "inbox";
    public static final String MODULE_BOOKING = "booking";
    public static final String MODULE_FUNNEL = "funnel";
    public static final String MODULE_PAYMENT = "payment";
    public static final String MODULE_ADMIN = "admin";
    public static final String MODULE_PORTAL = "portal";

    private static final List<String> KNOWN_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            CONFIG, EVENT, OUTBOUND, INBOUND
    ));

    private static final List<String> KNOWN_MODULES = Collections.unmodifiableList(Arrays.asList(
            MODULE_SETTINGS, MODULE_CHANNEL, MODULE_SOCIAL, MODULE_WHATSAPP, MODULE_MESSENGER,
            MODULE_TELEGRAM, MODULE_INBOX, MODULE_BOOKING, MODULE_FUNNEL, MODULE_PAYMENT,
            MODULE_ADMIN, MODULE_PORTAL
    ));

    private static final int MAX_DETAIL = 4000;
    private static final Pattern TENANT_IN_PATH = Pattern.compile(
            "/(?:settings/[^/]+|engine|channels|child|inbox|leads|knowledge|promotions|promo-schedules|routing|admin|billing|social)/([^/]+)",
            Pattern.CASE_INSENSITIVE);

    private final TelemetryLogRepository telemetryLogRepository;
    private final TenantRepository tenantRepository;
    private final PortalAuthService portalAuthService;

    public TelemetryService(TelemetryLogRepository telemetryLogRepository,
                            TenantRepository tenantRepository,
                            @Lazy PortalAuthService portalAuthService) {
        // @Lazy: PortalAuth depends on billing, which records payment telemetry.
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
            row.setModule(moduleFromPath(path));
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
            if (pathTenant == null) {
                pathTenant = tenantCodeFromDetail(rawDetail);
            }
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

    /** Channel Graph/API send (WhatsApp, Messenger, Telegram, social publish). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordOutbound(String module, String action, String resource, String rawDetail,
                               Long tenantId, String tenantCode, int statusCode) {
        recordChannel(OUTBOUND, "OUT", module, action, resource, rawDetail, tenantId, tenantCode, statusCode);
    }

    /** Inbound webhook message accepted for a company. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordInbound(String module, String action, String resource, String rawDetail,
                              Long tenantId, String tenantCode, int statusCode) {
        recordChannel(INBOUND, "IN", module, action, resource, rawDetail, tenantId, tenantCode, statusCode);
    }

    /** Non-HTTP business event (payment, comment sync, etc.). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEvent(String module, String action, String resource, String rawDetail,
                            Long tenantId, String tenantCode, int statusCode) {
        recordChannel(EVENT, "EVT", module, action, resource, rawDetail, tenantId, tenantCode, statusCode);
    }

    private void recordChannel(String category, String httpMethod, String module, String action,
                               String resource, String rawDetail, Long tenantId, String tenantCode, int statusCode) {
        try {
            TelemetryLog row = new TelemetryLog();
            row.setCategory(category);
            row.setModule(module == null || module.trim().isEmpty()
                    ? MODULE_PORTAL : module.trim().toLowerCase(Locale.ROOT));
            row.setHttpMethod(httpMethod);
            row.setResource(clip(resource == null ? action : resource, 512));
            row.setAction(clip(action == null ? category.toLowerCase(Locale.ROOT) : action, 64));
            row.setDetail(redact(rawDetail));
            row.setStatusCode(Integer.valueOf(statusCode));
            row.setActor("system");
            row.setTenantId(tenantId);
            if (tenantCode != null && !tenantCode.trim().isEmpty()) {
                row.setTenantCode(tenantCode.trim());
            } else if (tenantId != null) {
                Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
                if (tenant != null) {
                    row.setTenantCode(tenant.getCode());
                }
            }
            telemetryLogRepository.save(row);
        } catch (RuntimeException ex) {
            log.warn("Telemetry {} write failed: {}", category, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForTenant(Tenant tenant, int limit) {
        return listForTenant(tenant, limit, null, null);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForTenant(Tenant tenant, int limit, String category, String module) {
        int size = limit <= 0 ? 100 : Math.min(limit, 500);
        String cat = blankToEmpty(category);
        String mod = blankToEmpty(module);
        PageRequest page = PageRequest.of(0, size);
        List<TelemetryLog> rows;
        if (tenant.getId() != null) {
            rows = telemetryLogRepository.findFilteredForTenant(
                    tenant.getId(), tenant.getCode() == null ? "" : tenant.getCode(), cat, mod, page);
        } else if (cat.isEmpty() && mod.isEmpty()) {
            rows = telemetryLogRepository.findByTenantCodeIgnoreCaseOrderByCreatedAtDesc(tenant.getCode(), page);
        } else {
            rows = telemetryLogRepository.findFilteredByTenantCode(tenant.getCode(), cat, mod, page);
        }
        return toMaps(rows);
    }

    /** Superuser: all companies, optional company text filter on tenant_code. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAll(int limit, String companyFilter, String category, String module) {
        int size = limit <= 0 ? 100 : Math.min(limit, 500);
        String company = blankToEmpty(companyFilter);
        String cat = blankToEmpty(category);
        String mod = blankToEmpty(module);
        PageRequest page = PageRequest.of(0, size);
        return toMaps(telemetryLogRepository.findFilteredAll(company, cat, mod, page));
    }

    private List<Map<String, Object>> toMaps(List<TelemetryLog> rows) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < rows.size(); i++) {
            out.add(toMap(rows.get(i)));
        }
        return out;
    }

    public List<String> knownCategories() {
        return KNOWN_CATEGORIES;
    }

    public List<String> knownModules() {
        return KNOWN_MODULES;
    }

    public static Map<String, Object> toMap(TelemetryLog row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("tenantCode", row.getTenantCode());
        m.put("actor", row.getActor());
        m.put("category", row.getCategory());
        m.put("module", row.getModule());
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
        // Auth noise, telemetry itself, ask chat, Meta/Telegram webhooks (logged as INBOUND in services).
        if (p.startsWith("/api/auth/login") || p.startsWith("/api/auth/touch") || p.startsWith("/api/auth/logout")
                || p.startsWith("/api/telemetry") || p.startsWith("/api/ask")
                || p.startsWith("/webhooks") || p.contains("/suggest")) {
            return null;
        }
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

    public static String moduleFromPath(String path) {
        if (path == null) {
            return MODULE_PORTAL;
        }
        String p = path.toLowerCase(Locale.ROOT);
        if (p.contains("/billing") || p.contains("/payment") || p.contains("/checkout") || p.contains("/stripe")) {
            return MODULE_PAYMENT;
        }
        if (p.contains("/whatsapp") || p.contains("/wa/")) {
            return MODULE_WHATSAPP;
        }
        if (p.contains("/messenger") || p.contains("/facebook/page") || p.contains("/fb/")) {
            return MODULE_MESSENGER;
        }
        if (p.contains("/telegram")) {
            return MODULE_TELEGRAM;
        }
        if (p.contains("/social")) {
            return MODULE_SOCIAL;
        }
        if (p.contains("/channels/") || p.contains("/channel")) {
            return MODULE_CHANNEL;
        }
        if (p.contains("/inbox/")) {
            return MODULE_INBOX;
        }
        if (p.contains("/booking")) {
            return MODULE_BOOKING;
        }
        if (p.contains("/funnel/")) {
            return MODULE_FUNNEL;
        }
        if (p.startsWith("/api/settings/") || p.startsWith("/api/engine/") || p.contains("/knowledge/")
                || p.contains("/promotions/") || p.contains("/promo-schedules/") || p.contains("/agents")
                || p.contains("/routing") || p.startsWith("/api/ingest")) {
            return MODULE_SETTINGS;
        }
        if (p.startsWith("/api/admin/") || p.startsWith("/api/tenants") || p.contains("/platform")
                || p.startsWith("/api/child/")) {
            return MODULE_ADMIN;
        }
        return MODULE_PORTAL;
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
                || p.contains("/social/") && p.endsWith("/publish")
                || p.startsWith("/api/billing/");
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

    /** Short preview for channel message bodies (no secrets expected). */
    public static String preview(String text, int max) {
        if (text == null) {
            return "";
        }
        String trimmed = text.replace('\n', ' ').trim();
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, max) + "…";
    }

    /** Pull tenantCode from JSON body when the path has no company segment (e.g. /api/social/schedule). */
    static String tenantCodeFromDetail(String rawDetail) {
        if (rawDetail == null || rawDetail.trim().isEmpty()) {
            return null;
        }
        Matcher m = Pattern.compile("\"tenantCode\"\\s*:\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE)
                .matcher(rawDetail);
        if (m.find()) {
            String code = m.group(1).trim();
            return code.isEmpty() ? null : code;
        }
        return null;
    }

    private static String tenantCodeFromPath(String path) {
        if (path == null) {
            return null;
        }
        Matcher m = TENANT_IN_PATH.matcher(path);
        if (m.find()) {
            return m.group(1);
        }
        Matcher leads = Pattern.compile("/api/leads/([^/]+)/", Pattern.CASE_INSENSITIVE).matcher(path);
        if (leads.find()) {
            return leads.group(1);
        }
        Matcher child = Pattern.compile("/api/child/([^/]+)", Pattern.CASE_INSENSITIVE).matcher(path);
        if (child.find()) {
            return child.group(1);
        }
        Matcher billing = Pattern.compile("/api/billing/([^/]+)", Pattern.CASE_INSENSITIVE).matcher(path);
        if (billing.find()) {
            String seg = billing.group(1);
            if (!"webhook".equalsIgnoreCase(seg) && !"checkout".equalsIgnoreCase(seg)
                    && !"portal".equalsIgnoreCase(seg) && !"confirm".equalsIgnoreCase(seg)
                    && !"success".equalsIgnoreCase(seg) && !"cancel".equalsIgnoreCase(seg)) {
                return seg;
            }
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

    private static String blankToEmpty(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return "all".equalsIgnoreCase(trimmed) ? "" : trimmed;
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
