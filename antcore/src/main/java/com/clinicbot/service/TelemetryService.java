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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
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

    /** API request. Same role as RQI on the RHB audit log. */
    public static final String RQI = "RQI";
    /** API response. Same role as RPO on the RHB audit log. */
    public static final String RPO = "RPO";
    /** Call we make to another provider. */
    public static final String HTTP_REQ = "HTTP_REQ";
    /** Answer from a call we make to another provider. */
    public static final String HTTP_RES = "HTTP_RES";
    /** Older name for {@link #RQI}. New rows are stored as RQI. */
    public static final String API_REQ = "API_REQ";
    /** Older name for {@link #RPO}. New rows are stored as RPO. */
    public static final String API_RES = "API_RES";
    /** @deprecated legacy rows; new writes use API_REQ / API_RES */
    public static final String CONFIG = "CONFIG";
    /** @deprecated legacy rows; new writes use API_REQ / API_RES */
    public static final String EVENT = "EVENT";
    /** @deprecated legacy rows; new writes use API_REQ / API_RES */
    public static final String OUTBOUND = "OUTBOUND";
    /** @deprecated legacy rows; new writes use API_REQ / API_RES */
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
    public static final String MODULE_LLM = "llm";
    public static final String MODULE_EXTERNAL = "external";

    public static final String SOURCE_ANTCORE = "antcore";

    private static final ZoneId MALAYSIA = ZoneId.of("Asia/Kuala_Lumpur");
    /** Used when the log has no start filter. */
    static final Instant OPEN_START = Instant.parse("1970-01-01T00:00:00Z");
    /** Used when the log has no end filter. */
    static final Instant OPEN_END = Instant.parse("9999-12-31T23:59:59Z");

    private static final List<String> KNOWN_CATEGORIES = Collections.unmodifiableList(Arrays.asList(
            RQI, RPO, HTTP_REQ, HTTP_RES, CONFIG, EVENT, OUTBOUND, INBOUND
    ));

    private static final List<String> KNOWN_MODULES = Collections.unmodifiableList(Arrays.asList(
            MODULE_SETTINGS, MODULE_CHANNEL, MODULE_SOCIAL, MODULE_WHATSAPP, MODULE_MESSENGER,
            MODULE_TELEGRAM, MODULE_INBOX, MODULE_BOOKING, MODULE_FUNNEL, MODULE_PAYMENT,
            MODULE_ADMIN, MODULE_PORTAL, MODULE_LLM, MODULE_EXTERNAL
    ));

    private static final int MAX_DETAIL = 4000;
    private static final int MAX_ACTION = 128;
    private static final Pattern TENANT_IN_PATH = Pattern.compile(
            "/(?:settings/[^/]+|engine|channels|child|inbox|leads|knowledge|promotions|promo-schedules|routing|admin|billing|social)/([^/]+)",
            Pattern.CASE_INSENSITIVE);

    private final TelemetryLogRepository telemetryLogRepository;
    private final TenantRepository tenantRepository;
    private final PortalAuthService portalAuthService;
    private final TransactionTemplate requiresNew;

    public TelemetryService(TelemetryLogRepository telemetryLogRepository,
                            TenantRepository tenantRepository,
                            @Lazy PortalAuthService portalAuthService,
                            PlatformTransactionManager transactionManager) {
        // @Lazy: PortalAuth depends on billing, which records payment telemetry.
        this.telemetryLogRepository = telemetryLogRepository;
        this.tenantRepository = tenantRepository;
        this.portalAuthService = portalAuthService;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNew = template;
    }

    /**
     * A failed log row must not escape. Catching inside {@code @Transactional} marks that
     * transaction rollback-only, and the commit then throws
     * "Transaction silently rolled back because it has been marked as rollback-only",
     * which was aborting Facebook comment replies.
     */
    private void writeNew(String label, Runnable body) {
        try {
            requiresNew.execute(new TransactionCallbackWithoutResult() {
                @Override
                protected void doInTransactionWithoutResult(TransactionStatus status) {
                    body.run();
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Telemetry {} write failed: {}", label, ex.getMessage());
        }
    }

    /**
     * Our own API: one RQI or RPO row.
     * Operation name is the API name: {@code METHOD /path}.
     */
    public void recordAntcoreHop(String phase, String httpMethod, String path, String rawDetail,
                                  int statusCode, String authorization) {
        final String method = httpMethod == null ? "" : httpMethod.toUpperCase(Locale.ROOT);
        final String apiName = apiName(method, path);
        final String category = auditType(phase);
        writeNew("antcore " + category, new Runnable() {
            @Override
            public void run() {
                TelemetryLog row = newBaseRow(category, moduleFromPath(path), method, path, apiName, rawDetail, statusCode);
                row.setMessageId(TelemetryContext.getOrCreateMessageId());
                applyActor(row, authorization);
                applyTenantFromPathOrDetail(row, path, rawDetail);
                if (RPO.equals(category) && statusCode >= 400) {
                    applyHttpError(row, statusCode, rawDetail, SOURCE_ANTCORE);
                }
                telemetryLogRepository.save(row);
            }
        });
    }

    /**
     * Call to an external API (Meta, OpenAI, Runway, …).
     * Audit type is HTTP_REQ or HTTP_RES. Operation name is that API: {@code METHOD host/path}.
     */
    public void recordExternalHop(String phase, String httpMethod, String url, String rawDetail,
                                  int statusCode, String errorSource) {
        final String method = httpMethod == null ? "" : httpMethod.toUpperCase(Locale.ROOT);
        final String apiName = externalApiName(method, url);
        final String category = externalAuditType(phase);
        final String source = errorSource == null || errorSource.trim().isEmpty()
                ? sourceFromUrl(url) : errorSource.trim();
        writeNew("external " + category, new Runnable() {
            @Override
            public void run() {
                TelemetryLog row = newBaseRow(category, moduleFromExternalUrl(url), method,
                        clip(url, 512), apiName, rawDetail, statusCode);
                row.setMessageId(TelemetryContext.getOrCreateMessageId());
                row.setActor("system");
                if (HTTP_RES.equals(category) && statusCode >= 400) {
                    applyHttpError(row, statusCode, rawDetail, source);
                }
                telemetryLogRepository.save(row);
            }
        });
    }

    /** @deprecated Prefer {@link #recordAntcoreHop}; kept for older call sites. */
    public void record(String category, String httpMethod, String path, String rawDetail,
                       int statusCode, String authorization) {
        String phase = API_RES.equals(category) || RPO.equals(category) || EVENT.equals(category) || CONFIG.equals(category)
                ? API_RES : API_REQ;
        if (CONFIG.equals(category) || EVENT.equals(category)) {
            // Historical filter wrote one row after success; emit RES so UI shows API_RES.
            phase = API_RES;
        }
        recordAntcoreHop(phase, httpMethod, path, rawDetail, statusCode, authorization);
    }

    /** Channel Graph/API send (WhatsApp, Messenger, Telegram, social publish). */
    public void recordOutbound(String module, String action, String resource, String rawDetail,
                               Long tenantId, String tenantCode, int statusCode) {
        recordChannel(HTTP_RES, "OUT", module, action, resource, rawDetail, tenantId, tenantCode, statusCode,
                statusCode >= 400 ? module : null);
    }

    /** Inbound webhook message accepted for a company. */
    public void recordInbound(String module, String action, String resource, String rawDetail,
                              Long tenantId, String tenantCode, int statusCode) {
        recordChannel(RQI, "IN", module, action, resource, rawDetail, tenantId, tenantCode, statusCode, null);
    }

    /** Non-HTTP business event (payment, comment sync, etc.). */
    public void recordEvent(String module, String action, String resource, String rawDetail,
                            Long tenantId, String tenantCode, int statusCode) {
        recordChannel(RPO, "EVT", module, action, resource, rawDetail, tenantId, tenantCode, statusCode,
                statusCode >= 400 ? module : null);
    }

    private void recordChannel(final String category, final String httpMethod, final String module, final String action,
                               final String resource, final String rawDetail, final Long tenantId, final String tenantCode,
                               final int statusCode, final String errorSource) {
        writeNew(category, new Runnable() {
            @Override
            public void run() {
                String apiName = action == null || action.trim().isEmpty()
                        ? (httpMethod + " " + (resource == null ? "" : resource))
                        : action.trim();
                TelemetryLog row = newBaseRow(category, module, httpMethod, resource, apiName, rawDetail, statusCode);
                row.setMessageId(TelemetryContext.getOrCreateMessageId());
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
                if (errorSource != null && statusCode >= 400) {
                    applyHttpError(row, statusCode, rawDetail, errorSource);
                }
                telemetryLogRepository.save(row);
            }
        });
    }

    private TelemetryLog newBaseRow(String category, String module, String httpMethod, String resource,
                                    String apiName, String rawDetail, int statusCode) {
        TelemetryLog row = new TelemetryLog();
        row.setCategory(category == null ? RQI : storeAuditType(category));
        row.setModule(clip(module == null || module.trim().isEmpty()
                ? MODULE_PORTAL : module.trim().toLowerCase(Locale.ROOT), 32));
        row.setHttpMethod(clip(httpMethod == null ? "" : httpMethod, 16));
        row.setResource(clip(resource == null ? apiName : resource, 512));
        row.setAction(clip(apiName == null ? row.getResource() : apiName, MAX_ACTION));
        row.setDetail(redact(rawDetail));
        row.setStatusCode(Integer.valueOf(statusCode));
        String deviceIp = TelemetryContext.peekDeviceIp();
        if (deviceIp != null && !deviceIp.isEmpty()) {
            row.setDeviceIp(deviceIp);
        }
        return row;
    }

    private void applyActor(TelemetryLog row, String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        if (actor != null) {
            row.setActor(actorLabel(actor));
            if (actor.getTenant() != null) {
                row.setTenantId(actor.getTenant().getId());
                row.setTenantCode(actor.getTenant().getCode());
            }
        }
        if (row.getActor() == null || row.getActor().isEmpty()) {
            row.setActor("system");
        }
    }

    private void applyTenantFromPathOrDetail(TelemetryLog row, String path, String rawDetail) {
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
    }

    static void applyHttpError(TelemetryLog row, int statusCode, String rawDetail, String errorSource) {
        ParsedError parsed = parseError(rawDetail, statusCode);
        row.setErrorCode(clip(parsed.code, 64));
        row.setErrorReason(clip(parsed.reason, 512));
        row.setErrorSource(clip(errorSource == null ? SOURCE_ANTCORE : errorSource, 64));
    }

    /** Operation / API name shown in the UI. */
    public static String apiName(String method, String path) {
        String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        String p = path == null ? "" : path.trim();
        if (p.isEmpty()) {
            return m.isEmpty() ? "unknown" : m;
        }
        int q = p.indexOf('?');
        if (q >= 0) {
            p = p.substring(0, q);
        }
        if (m.isEmpty()) {
            return clip(p, MAX_ACTION);
        }
        return clip(m + " " + p, MAX_ACTION);
    }

    public static String externalApiName(String method, String url) {
        if (url == null || url.trim().isEmpty()) {
            return apiName(method, "");
        }
        try {
            java.net.URI uri = java.net.URI.create(url.trim());
            String host = uri.getHost() == null ? "" : uri.getHost();
            String path = uri.getPath() == null || uri.getPath().isEmpty() ? "/" : uri.getPath();
            String target = host.isEmpty() ? path : host + path;
            return apiName(method, target);
        } catch (RuntimeException ex) {
            return apiName(method, url);
        }
    }

    public static String sourceFromUrl(String url) {
        if (url == null) {
            return MODULE_EXTERNAL;
        }
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains("graph.facebook.com") || u.contains("facebook.com") || u.contains("whatsapp")) {
            return "meta";
        }
        if (u.contains("api.openai.com") || u.contains("openai")) {
            return "openai";
        }
        if (u.contains("api.anthropic.com") || u.contains("anthropic")) {
            return "anthropic";
        }
        if (u.contains("googleapis.com") || u.contains("generativelanguage")) {
            return "google";
        }
        if (u.contains("api.x.ai") || u.contains("x.ai")) {
            return "grok";
        }
        if (u.contains("dashscope") || u.contains("aliyun") || u.contains("qwen")) {
            return "qwen";
        }
        if (u.contains("deepseek")) {
            return "deepseek";
        }
        if (u.contains("runway") || u.contains("api.dev.runwayml.com")) {
            return "runway";
        }
        if (u.contains("api.telegram.org")) {
            return "telegram";
        }
        if (u.contains("stripe.com")) {
            return "stripe";
        }
        try {
            String host = java.net.URI.create(url).getHost();
            if (host != null && !host.isEmpty()) {
                return clip(host, 64);
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return MODULE_EXTERNAL;
    }

    public static String moduleFromExternalUrl(String url) {
        String source = sourceFromUrl(url);
        if ("meta".equals(source) || "whatsapp".equals(source)) {
            if (url != null && url.toLowerCase(Locale.ROOT).contains("messenger")) {
                return MODULE_MESSENGER;
            }
            return MODULE_WHATSAPP;
        }
        if ("telegram".equals(source)) {
            return MODULE_TELEGRAM;
        }
        if ("stripe".equals(source)) {
            return MODULE_PAYMENT;
        }
        if ("openai".equals(source) || "anthropic".equals(source) || "google".equals(source)
                || "grok".equals(source) || "qwen".equals(source) || "deepseek".equals(source)
                || "runway".equals(source)) {
            return MODULE_LLM;
        }
        return MODULE_EXTERNAL;
    }

    static final class ParsedError {
        final String code;
        final String reason;

        ParsedError(String code, String reason) {
            this.code = code;
            this.reason = reason;
        }
    }

    static ParsedError parseError(String rawDetail, int statusCode) {
        String fallbackCode = String.valueOf(statusCode);
        String fallbackReason = "HTTP " + statusCode;
        if (rawDetail == null || rawDetail.trim().isEmpty()) {
            return new ParsedError(fallbackCode, fallbackReason);
        }
        String text = rawDetail.trim();
        Matcher codeM = Pattern.compile("\"(?:code|error_code|errorCode)\"\\s*:\\s*\"?([^\",}]+)\"?",
                Pattern.CASE_INSENSITIVE).matcher(text);
        Matcher msgM = Pattern.compile("\"(?:message|error_message|errorMessage|error_reason|errorReason|error)\"\\s*:\\s*\"([^\"]+)\"",
                Pattern.CASE_INSENSITIVE).matcher(text);
        String code = codeM.find() ? codeM.group(1).trim() : fallbackCode;
        String reason = msgM.find() ? msgM.group(1).trim() : null;
        if (reason == null) {
            Matcher errObj = Pattern.compile("\"error\"\\s*:\\s*\"([^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(text);
            if (errObj.find()) {
                reason = errObj.group(1).trim();
            }
        }
        if (reason == null || reason.isEmpty()) {
            reason = preview(text, 180);
            if (reason.isEmpty()) {
                reason = fallbackReason;
            }
        }
        return new ParsedError(code, reason);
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
        return listAll(limit, 0, companyFilter, category, module, null, null, null);
    }

    /**
     * One page of the superuser log. Every page is 50 rows. {@code offset} is a multiple
     * of 50, counted from the newest row. {@code from} and {@code to} are inclusive
     * instants (or a Malaysia wall-clock time). Blank means no bound.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAll(int limit, int offset, String companyFilter, String category, String module,
                                             String from, String to, String username) {
        int size = 50;
        int start = Math.max(0, offset);
        int pageIndex = start / size;
        String company = blankToEmpty(companyFilter);
        String cat = blankToEmpty(category);
        String mod = blankToEmpty(module);
        String user = blankToEmpty(username);
        PageRequest page = PageRequest.of(pageIndex, size);
        return toMaps(telemetryLogRepository.findFilteredAll(
                company, cat, mod, user, rangeStart(from), rangeEnd(to), page));
    }

    /** Inclusive start. A minute with no seconds starts at :00. Blank is unbounded. */
    public static Instant rangeStart(String raw) {
        Instant parsed = parseFilterTime(raw, false);
        return parsed == null ? OPEN_START : parsed;
    }

    /** Inclusive end. A minute with no seconds includes through :59. Blank is unbounded. */
    public static Instant rangeEnd(String raw) {
        Instant parsed = parseFilterTime(raw, true);
        return parsed == null ? OPEN_END : parsed;
    }

    static Instant parseFilterTime(String raw, boolean end) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        boolean minuteOnly = value.length() == 16 && value.charAt(10) == 'T' && value.indexOf(':') == value.lastIndexOf(':');
        if (minuteOnly) {
            value = value + (end ? ":59" : ":00");
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeException ignored) {
            try {
                return OffsetDateTime.parse(value).toInstant();
            } catch (DateTimeException offsetMiss) {
                try {
                    return LocalDateTime.parse(value).atZone(MALAYSIA).toInstant();
                } catch (DateTimeException again) {
                    return null;
                }
            }
        }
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

    /** Our own API uses RQI and RPO. A call to another provider uses HTTP_REQ and HTTP_RES. */
    public static String auditType(String phase) {
        return storeAuditType(phase);
    }

    /** Audit type stored for our own API. External hops use {@link #externalAuditType}. */
    public static String storeAuditType(String phase) {
        if (phase == null) {
            return RQI;
        }
        String value = phase.trim();
        if (HTTP_RES.equalsIgnoreCase(value)) {
            return HTTP_RES;
        }
        if (HTTP_REQ.equalsIgnoreCase(value)) {
            return HTTP_REQ;
        }
        if (API_RES.equalsIgnoreCase(value) || RPO.equalsIgnoreCase(value)) {
            return RPO;
        }
        if (API_REQ.equalsIgnoreCase(value) || RQI.equalsIgnoreCase(value)) {
            return RQI;
        }
        return value;
    }

    /** Request or response for a call we make to another provider. */
    public static String externalAuditType(String phase) {
        if (phase == null) {
            return HTTP_REQ;
        }
        String value = phase.trim();
        if (API_RES.equalsIgnoreCase(value) || RPO.equalsIgnoreCase(value) || HTTP_RES.equalsIgnoreCase(value)) {
            return HTTP_RES;
        }
        return HTTP_REQ;
    }

    /**
     * Older external rows were stored as RQI or RPO. A URL, or an OUT channel send,
     * is a call to another provider and shows as HTTP_REQ or HTTP_RES.
     */
    public static String displayAuditType(String stored, String resource, String httpMethod) {
        String type = storeAuditType(stored);
        if (!isExternalCall(resource, httpMethod)) {
            return type;
        }
        if (RQI.equals(type) || HTTP_REQ.equals(type)) {
            return HTTP_REQ;
        }
        if (RPO.equals(type) || HTTP_RES.equals(type)) {
            return HTTP_RES;
        }
        return type;
    }

    static boolean isExternalCall(String resource, String httpMethod) {
        if (httpMethod != null && "OUT".equalsIgnoreCase(httpMethod.trim())) {
            return true;
        }
        if (resource == null) {
            return false;
        }
        String value = resource.trim().toLowerCase(Locale.ROOT);
        return value.startsWith("http://") || value.startsWith("https://");
    }

    static String auditParam(TelemetryLog row) {
        if (row == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        if (row.getStatusCode() != null && row.getStatusCode().intValue() != 0) {
            out.append("op_status_code=").append(row.getStatusCode().intValue());
        }
        if (row.getModule() != null && !row.getModule().trim().isEmpty()) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append("module=").append(row.getModule().trim());
        }
        if (row.getErrorCode() != null && !row.getErrorCode().trim().isEmpty()) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append("error_code=").append(row.getErrorCode().trim());
        }
        if (out.length() == 0) {
            return "";
        }
        return "{" + out.toString() + "}";
    }

    public static Map<String, Object> toMap(TelemetryLog row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("messageId", row.getMessageId());
        m.put("tenantCode", row.getTenantCode());
        m.put("actor", row.getActor());
        m.put("category", displayAuditType(row.getCategory(), row.getResource(), row.getHttpMethod()));
        m.put("auditParam", auditParam(row));
        m.put("remoteAddress", row.getDeviceIp() == null ? "" : row.getDeviceIp());
        m.put("username", row.getActor() == null ? "" : row.getActor());
        m.put("userId", "");
        m.put("referenceId", "");
        m.put("module", row.getModule());
        m.put("action", row.getAction());
        m.put("operationName", row.getAction());
        m.put("resource", row.getResource());
        m.put("httpMethod", row.getHttpMethod());
        m.put("detail", row.getDetail());
        m.put("statusCode", row.getStatusCode());
        m.put("errorCode", row.getErrorCode());
        m.put("errorReason", row.getErrorReason());
        m.put("errorSource", row.getErrorSource());
        m.put("deviceIp", row.getDeviceIp());
        m.put("createdAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString());
        return m;
    }

    /**
     * Whether this antcore HTTP call should emit API_REQ + API_RES.
     * Returns a legacy category hint (CONFIG/EVENT) or API_REQ for webhooks; null = skip.
     */
    public static String classify(String method, String path) {
        if (path == null || method == null) {
            return null;
        }
        String m = method.toUpperCase(Locale.ROOT);
        String p = path.toLowerCase(Locale.ROOT);
        // Channel webhooks: always hop-trace (GET verify + POST inbound).
        if (p.startsWith("/webhooks/")) {
            if ("GET".equals(m) || "POST".equals(m)) {
                return API_REQ;
            }
            return null;
        }
        if ("GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m)) {
            return null;
        }
        if (!p.startsWith("/api/")) {
            return null;
        }
        // Auth noise, telemetry itself, ask chat, suggest endpoints.
        if (p.startsWith("/api/auth/login") || p.startsWith("/api/auth/touch") || p.startsWith("/api/auth/logout")
                || p.startsWith("/api/auth/forgot") || p.startsWith("/api/auth/reset")
                || p.startsWith("/api/telemetry") || p.startsWith("/api/ask")
                || p.contains("/suggest")) {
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
        if (p.contains("/webhooks/meta/whatsapp") || p.contains("/whatsapp") || p.contains("/wa/")) {
            return MODULE_WHATSAPP;
        }
        if (p.contains("/webhooks/meta/messenger") || p.contains("/messenger")
                || p.contains("/facebook/page") || p.contains("/fb/")) {
            return MODULE_MESSENGER;
        }
        if (p.contains("/webhooks/telegram") || p.contains("/telegram")) {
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
        text = text.replaceAll("https://[^\\s\"']*(?:fbsbx\\.com|lookaside)[^\\s\"']*", "[media]");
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
