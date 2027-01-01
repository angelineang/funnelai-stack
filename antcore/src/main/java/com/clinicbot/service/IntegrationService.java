package com.clinicbot.service;

import com.clinicbot.config.IntegrationProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.IntegrationConnection;
import com.clinicbot.domain.IntegrationRecord;
import com.clinicbot.domain.IntegrationSyncLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.PublicApiKey;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.IntegrationConnectionRepository;
import com.clinicbot.repository.IntegrationRecordRepository;
import com.clinicbot.repository.IntegrationSyncLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PublicApiKeyRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Integrations hub: Google Sheets, Shopify, WooCommerce, HubSpot, Zapier/webhooks,
 * and public API keys. Honesty rules: a connection is CONNECTED only after a real
 * test/sync call succeeds; missing config reports exactly what is missing; secrets
 * are AES-GCM encrypted at rest (ModelKeyCrypto) and never returned to the portal.
 */
@Service
public class IntegrationService {

    public static final List<String> PROVIDERS = Arrays.asList(
            IntegrationConnection.GOOGLE_SHEETS, IntegrationConnection.SHOPIFY,
            IntegrationConnection.WOOCOMMERCE, IntegrationConnection.HUBSPOT,
            IntegrationConnection.ZAPIER, IntegrationConnection.MAKE, IntegrationConnection.WEBHOOK,
            IntegrationConnection.META_CAPI, IntegrationConnection.TIKTOK_EVENTS);
    public static final List<String> EVENTS = Arrays.asList(
            "lead.created", "booking.created", "booking.confirmed",
            "payment.paid", "handover.created", "handover.resolved", "test.ping");
    /** Webhook-style providers: signed outbound POST + signed inbound lead POST. */
    public static final List<String> WEBHOOK_PROVIDERS = Arrays.asList(
            IntegrationConnection.ZAPIER, IntegrationConnection.MAKE, IntegrationConnection.WEBHOOK);
    /** Conversion providers: server events for ad attribution. */
    public static final List<String> CONVERSION_PROVIDERS = Arrays.asList(
            IntegrationConnection.META_CAPI, IntegrationConnection.TIKTOK_EVENTS);
    public static final int MAX_ATTEMPTS = 5;
    static final long[] RETRY_BACKOFF_MINUTES = {1L, 5L, 30L, 120L, 720L};

    static boolean isWebhookProvider(String provider) {
        return WEBHOOK_PROVIDERS.contains(provider);
    }
    static boolean isConversionProvider(String provider) {
        return CONVERSION_PROVIDERS.contains(provider);
    }
    public static final List<String> SCOPES = Arrays.asList(
            "leads:read", "leads:write", "bookings:read", "bookings:write");

    private final IntegrationConnectionRepository connections;
    private final IntegrationSyncLogRepository logs;
    private final IntegrationRecordRepository records;
    private final PublicApiKeyRepository apiKeys;
    private final LeadRepository leads;
    private final BookingRequestRepository bookings;
    private final TenantRepository tenants;
    private final ModelKeyCrypto crypto;
    private final IntegrationProperties props;
    private final RestTemplate http;
    private final ObjectMapper json = new ObjectMapper();
    private final SecureRandom random = new SecureRandom();
    /** keyId -> [windowMinute, count] for public API rate limiting. */
    private final ConcurrentHashMap<Long, long[]> rateWindows = new ConcurrentHashMap<Long, long[]>();
    private CustomerPaymentRepository payments;

    @Autowired(required = false)
    public void setPayments(CustomerPaymentRepository payments) { this.payments = payments; }

    public IntegrationService(IntegrationConnectionRepository connections,
                              IntegrationSyncLogRepository logs,
                              IntegrationRecordRepository records,
                              PublicApiKeyRepository apiKeys,
                              LeadRepository leads,
                              BookingRequestRepository bookings,
                              TenantRepository tenants,
                              ModelKeyCrypto crypto,
                              IntegrationProperties props,
                              RestTemplate http) {
        this.connections = connections;
        this.logs = logs;
        this.records = records;
        this.apiKeys = apiKeys;
        this.leads = leads;
        this.bookings = bookings;
        this.tenants = tenants;
        this.crypto = crypto;
        this.props = props;
        this.http = http;
    }

    // ------------------------------------------------------------------ home
    public Map<String, Object> home(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> conns = new ArrayList<Map<String, Object>>();
        for (IntegrationConnection c : connections.findByTenantIdOrderByProviderAscIdAsc(tenant.getId())) {
            conns.add(connectionView(c));
        }
        out.put("connections", conns);
        out.put("providers", providerMeta());
        out.put("events", EVENTS);
        out.put("scopes", SCOPES);
        out.put("logs", logViews(tenant.getId()));
        out.put("records", recordViews(tenant.getId()));
        out.put("recordCounts", recordCounts(tenant.getId()));
        List<Map<String, Object>> keys = new ArrayList<Map<String, Object>>();
        for (PublicApiKey k : apiKeys.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) keys.add(apiKeyView(k));
        out.put("apiKeys", keys);
        out.put("docs", apiDocs());
        Map<String, Object> env = new LinkedHashMap<String, Object>();
        env.put("googleSheetsServiceAccount", Boolean.valueOf(notBlank(props.getGoogleSheetsServiceAccountJson())));
        env.put("googleSheetsSpreadsheet", Boolean.valueOf(notBlank(props.getGoogleSheetsSpreadsheetId())));
        env.put("googleOAuthClient", Boolean.valueOf(notBlank(props.getGoogleClientId())));
        env.put("encryptionReady", Boolean.valueOf(crypto.canEncrypt()));
        env.put("metaCapiDataset", Boolean.valueOf(notBlank(props.getMetaCapiDatasetId())));
        env.put("metaCapiToken", Boolean.valueOf(notBlank(props.getMetaCapiAccessToken())));
        env.put("tiktokPixel", Boolean.valueOf(notBlank(props.getTiktokPixelCode())));
        env.put("tiktokToken", Boolean.valueOf(notBlank(props.getTiktokAccessToken())));
        out.put("env", env);
        out.put("recipes", recipes());
        out.put("attribution", attributionSummary(tenant));
        out.put("retryQueue", Long.valueOf(logs.countByTenantIdAndStatusAndNextRetryAtIsNotNull(
                tenant.getId(), IntegrationSyncLog.FAILED)));
        return out;
    }

    public List<Map<String, Object>> providerMeta() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        out.add(meta(IntegrationConnection.GOOGLE_SHEETS, "Google Sheets",
                Arrays.asList("spreadsheetId", "leadsSheet", "bookingsSheet"),
                Arrays.asList("serviceAccountJson", "accessToken"),
                Arrays.asList("export_leads", "export_bookings", "import_leads", "sync_all")));
        out.add(meta(IntegrationConnection.SHOPIFY, "Shopify",
                Arrays.asList("shopDomain"), Arrays.asList("accessToken"),
                Arrays.asList("sync_orders", "sync_products", "sync_customers", "sync_all")));
        out.add(meta(IntegrationConnection.WOOCOMMERCE, "WooCommerce",
                Arrays.asList("siteUrl"), Arrays.asList("consumerKey", "consumerSecret"),
                Arrays.asList("sync_orders", "sync_products", "sync_customers", "sync_all")));
        out.add(meta(IntegrationConnection.HUBSPOT, "HubSpot",
                Collections.<String>emptyList(), Arrays.asList("accessToken"),
                Arrays.asList("sync_contacts", "sync_deals", "sync_all")));
        out.add(meta(IntegrationConnection.ZAPIER, "Zapier",
                Arrays.asList("webhookUrl", "events"), Collections.<String>emptyList(),
                Arrays.asList("send_test")));
        out.add(meta(IntegrationConnection.MAKE, "Make",
                Arrays.asList("webhookUrl", "events"), Collections.<String>emptyList(),
                Arrays.asList("send_test")));
        out.add(meta(IntegrationConnection.WEBHOOK, "Webhooks",
                Arrays.asList("webhookUrl", "events"), Collections.<String>emptyList(),
                Arrays.asList("send_test")));
        out.add(meta(IntegrationConnection.META_CAPI, "Meta Conversions API",
                Arrays.asList("datasetId", "testEventCode", "events"), Arrays.asList("accessToken"),
                Arrays.asList("send_test")));
        out.add(meta(IntegrationConnection.TIKTOK_EVENTS, "TikTok Events API",
                Arrays.asList("pixelCode", "testEventCode", "events"), Arrays.asList("accessToken"),
                Arrays.asList("send_test")));
        return out;
    }

    private Map<String, Object> meta(String id, String name, List<String> config,
                                     List<String> secrets, List<String> actions) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id); m.put("name", name);
        m.put("configFields", config); m.put("secretFields", secrets); m.put("actions", actions);
        return m;
    }

    public Map<String, Object> connectionView(IntegrationConnection c) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", c.getId());
        m.put("provider", c.getProvider());
        m.put("displayName", c.getDisplayName());
        m.put("status", c.isEnabled() ? c.getStatus() : IntegrationConnection.DISABLED);
        m.put("enabled", Boolean.valueOf(c.isEnabled()));
        m.put("config", parseMap(c.getConfigJson()));
        Map<String, Object> secretSet = new LinkedHashMap<String, Object>();
        for (String f : secretFields(c.getProvider())) {
            secretSet.put(f, Boolean.valueOf(notBlank(secretValue(c, f))));
        }
        m.put("secretSet", secretSet);
        m.put("hasWebhookSecret", Boolean.valueOf(notBlank(c.getWebhookSecretEncrypted())));
        m.put("missing", missingConfig(c));
        m.put("lastTestAt", c.getLastTestAt() == null ? null : c.getLastTestAt().toString());
        m.put("lastSyncAt", c.getLastSyncAt() == null ? null : c.getLastSyncAt().toString());
        m.put("lastError", c.getLastError());
        m.put("inboundPath", "/api/integrations/inbound/" + c.getId());
        return m;
    }

    public List<String> secretFields(String provider) {
        for (Map<String, Object> m : providerMeta()) {
            if (provider.equals(m.get("id"))) {
                @SuppressWarnings("unchecked")
                List<String> s = (List<String>) m.get("secretFields");
                return s;
            }
        }
        return Collections.emptyList();
    }

    /** Exact list of what is still needed before this connection can be tested. */
    public List<String> missingConfig(IntegrationConnection c) {
        List<String> missing = new ArrayList<String>();
        Map<String, Object> cfg = parseMap(c.getConfigJson());
        String p = c.getProvider();
        if (IntegrationConnection.GOOGLE_SHEETS.equals(p)) {
            if (!notBlank(str(cfg, "spreadsheetId")) && !notBlank(props.getGoogleSheetsSpreadsheetId()))
                missing.add("spreadsheetId");
            if (!notBlank(secretValue(c, "serviceAccountJson")) && !notBlank(secretValue(c, "accessToken"))
                    && !notBlank(props.getGoogleSheetsServiceAccountJson()))
                missing.add("serviceAccountJson or accessToken");
        } else if (IntegrationConnection.SHOPIFY.equals(p)) {
            if (!notBlank(str(cfg, "shopDomain"))) missing.add("shopDomain");
            if (!notBlank(secretValue(c, "accessToken"))) missing.add("accessToken");
        } else if (IntegrationConnection.WOOCOMMERCE.equals(p)) {
            if (!notBlank(str(cfg, "siteUrl"))) missing.add("siteUrl");
            if (!notBlank(secretValue(c, "consumerKey"))) missing.add("consumerKey");
            if (!notBlank(secretValue(c, "consumerSecret"))) missing.add("consumerSecret");
        } else if (IntegrationConnection.HUBSPOT.equals(p)) {
            if (!notBlank(secretValue(c, "accessToken"))) missing.add("accessToken");
        } else if (isWebhookProvider(p)) {
            if (!notBlank(str(cfg, "webhookUrl"))) missing.add("webhookUrl");
        } else if (IntegrationConnection.META_CAPI.equals(p)) {
            if (!notBlank(str(cfg, "datasetId")) && !notBlank(props.getMetaCapiDatasetId()))
                missing.add("datasetId");
            if (!notBlank(secretValue(c, "accessToken")) && !notBlank(props.getMetaCapiAccessToken()))
                missing.add("accessToken");
        } else if (IntegrationConnection.TIKTOK_EVENTS.equals(p)) {
            if (!notBlank(str(cfg, "pixelCode")) && !notBlank(props.getTiktokPixelCode()))
                missing.add("pixelCode");
            if (!notBlank(secretValue(c, "accessToken")) && !notBlank(props.getTiktokAccessToken()))
                missing.add("accessToken");
        }
        return missing;
    }

    // ------------------------------------------------------------------ CRUD
    @Transactional
    public Map<String, Object> saveConnection(Tenant tenant, Long id, Map<String, Object> body) {
        String provider = str(body, "provider");
        if (id == null && !PROVIDERS.contains(provider)) {
            throw new IllegalArgumentException("Unknown provider: " + provider);
        }
        IntegrationConnection c = id == null ? new IntegrationConnection()
                : connections.findByIdAndTenantId(id, tenant.getId())
                        .orElseThrow(() -> new IllegalArgumentException("Connection not found"));
        if (id == null) {
            c.setTenantId(tenant.getId());
            c.setProvider(provider);
        }
        if (body.containsKey("displayName")) c.setDisplayName(trim(str(body, "displayName")));
        if (body.get("enabled") instanceof Boolean) c.setEnabled((Boolean) body.get("enabled"));

        Map<String, Object> cfg = parseMap(c.getConfigJson());
        Object cfgIn = body.get("config");
        if (cfgIn instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) cfgIn).entrySet()) {
                String k = String.valueOf(e.getKey());
                String v = e.getValue() == null ? "" : String.valueOf(e.getValue()).trim();
                if (v.isEmpty()) cfg.remove(k); else cfg.put(k, v);
            }
        }
        validateConfig(c.getProvider(), cfg);
        c.setConfigJson(writeJson(cfg));

        Map<String, Object> secrets = parseMap(decryptOrEmpty(c.getSecretEncrypted()));
        Object secIn = body.get("secrets");
        boolean secretChanged = false;
        if (secIn instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) secIn).entrySet()) {
                String k = String.valueOf(e.getKey());
                String v = e.getValue() == null ? "" : String.valueOf(e.getValue()).trim();
                if (!secretFields(c.getProvider()).contains(k)) continue;
                if (v.isEmpty()) continue; // blank = keep existing secret
                secrets.put(k, v);
                secretChanged = true;
            }
        }
        if (secretChanged || (id == null && !secrets.isEmpty())) {
            c.setSecretEncrypted(crypto.encrypt(writeJson(secrets)));
        }
        String newWebhookSecret = null;
        boolean isWebhook = isWebhookProvider(c.getProvider());
        if (isWebhook && !notBlank(c.getWebhookSecretEncrypted())) {
            newWebhookSecret = "whsec_" + randomToken(24);
            c.setWebhookSecretEncrypted(crypto.encrypt(newWebhookSecret));
        }
        // Any config save invalidates a previous CONNECTED claim until re-tested.
        c.setStatus(IntegrationConnection.NOT_CONNECTED);
        c.setLastError(null);
        c.setUpdatedAt(Instant.now());
        c = connections.save(c);
        Map<String, Object> out = connectionView(c);
        if (newWebhookSecret != null) out.put("webhookSecretOnce", newWebhookSecret);
        return out;
    }

    private void validateConfig(String provider, Map<String, Object> cfg) {
        if (IntegrationConnection.SHOPIFY.equals(provider) && notBlank(str(cfg, "shopDomain"))) {
            String d = str(cfg, "shopDomain").toLowerCase()
                    .replace("https://", "").replace("http://", "").split("/")[0];
            if (!d.endsWith(".myshopify.com")) {
                throw new IllegalArgumentException("Shopify domain must look like your-store.myshopify.com");
            }
            cfg.put("shopDomain", d);
        }
        if (IntegrationConnection.WOOCOMMERCE.equals(provider) && notBlank(str(cfg, "siteUrl"))) {
            cfg.put("siteUrl", requirePublicHttps(str(cfg, "siteUrl"), "WooCommerce site URL"));
        }
        if (isWebhookProvider(provider) && notBlank(str(cfg, "webhookUrl"))) {
            cfg.put("webhookUrl", requirePublicHttps(str(cfg, "webhookUrl"), "Webhook URL"));
        }
        if (IntegrationConnection.META_CAPI.equals(provider) && notBlank(str(cfg, "datasetId"))
                && !str(cfg, "datasetId").trim().matches("[0-9]{5,30}")) {
            throw new IllegalArgumentException("Meta dataset ID must be the numeric ID from Events Manager");
        }
        if (IntegrationConnection.TIKTOK_EVENTS.equals(provider) && notBlank(str(cfg, "pixelCode"))
                && !str(cfg, "pixelCode").trim().matches("[A-Za-z0-9_-]{5,64}")) {
            throw new IllegalArgumentException("TikTok pixel code looks invalid — copy it from TikTok Events Manager");
        }
        if (notBlank(str(cfg, "events"))) {
            for (String e : str(cfg, "events").split("\\s*,\\s*")) {
                if (!e.isEmpty() && !"*".equals(e) && !EVENTS.contains(e)) {
                    throw new IllegalArgumentException("Unknown event: " + e + " (use: " + String.join(", ", EVENTS) + ")");
                }
            }
        }
    }

    /** SSRF guard: outbound calls only to public https hosts. */
    static String requirePublicHttps(String url, String label) {
        try {
            URI uri = new URI(url.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw new IllegalArgumentException(label + " must be a public https:// URL");
            }
            String host = uri.getHost().toLowerCase();
            if (host.equals("localhost") || host.endsWith(".local") || host.endsWith(".internal")
                    || host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")
                    || host.startsWith("169.254.") || host.equals("::1")
                    || host.matches("172\\.(1[6-9]|2\\d|3[01])\\..*")) {
                throw new IllegalArgumentException(label + " must not point to a private/internal address");
            }
            String s = url.trim();
            return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " is not a valid URL");
        }
    }

    @Transactional
    public Map<String, Object> rotateWebhookSecret(Tenant tenant, Long id) {
        IntegrationConnection c = require(tenant, id);
        String secret = "whsec_" + randomToken(24);
        c.setWebhookSecretEncrypted(crypto.encrypt(secret));
        c.setUpdatedAt(Instant.now());
        connections.save(c);
        Map<String, Object> out = connectionView(c);
        out.put("webhookSecretOnce", secret);
        return out;
    }

    @Transactional
    public void deleteConnection(Tenant tenant, Long id) {
        connections.delete(require(tenant, id));
    }

    public IntegrationConnection require(Tenant tenant, Long id) {
        return connections.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Connection not found"));
    }

    // ------------------------------------------------------------------ test + sync
    @Transactional
    public Map<String, Object> testConnection(Tenant tenant, Long id) {
        IntegrationConnection c = require(tenant, id);
        return runAction(tenant, c, "test", null);
    }

    @Transactional
    public Map<String, Object> sync(Tenant tenant, Long id, String action) {
        IntegrationConnection c = require(tenant, id);
        String act = notBlank(action) ? action.trim() : "sync_all";
        return runAction(tenant, c, act, null);
    }

    @Transactional
    public Map<String, Object> retryLog(Tenant tenant, Long logId) {
        IntegrationSyncLog log = logs.findByIdAndTenantId(logId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Log not found"));
        if (IntegrationSyncLog.SUCCESS.equals(log.getStatus())) {
            // Already delivered: retrying would duplicate the event at the receiver.
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("ok", Boolean.TRUE);
            out.put("message", "Already delivered — not sent again (no duplicate).");
            return out;
        }
        if (log.getConnectionId() == null) throw new IllegalArgumentException("This log has no connection to retry");
        IntegrationConnection c = require(tenant, log.getConnectionId());
        // Manual retry supersedes the scheduled one for this row.
        log.setNextRetryAt(null);
        logs.save(log);
        int attempt = (log.getAttemptCount() == null ? 1 : log.getAttemptCount().intValue()) + 1;
        if (log.getAction() != null && log.getAction().startsWith("event:")) {
            Map<String, Object> payload = parseMap(log.getPayloadJson());
            String event = log.getAction().substring("event:".length());
            if (isConversionProvider(c.getProvider())) {
                Map<String, Object> data = payload.get("data") instanceof Map
                        ? castMap(payload.get("data")) : payload;
                return deliverConversion(tenant, c, event, data, attempt);
            }
            return deliverEvent(tenant, c, event, payload, attempt);
        }
        return runAction(tenant, c, log.getAction() == null ? "test" : log.getAction(), log.getPayloadJson());
    }

    /** Auto-retry queue: due failed event deliveries, backoff 1m/5m/30m/2h/12h, max 5 attempts. */
    @Scheduled(fixedDelay = 60000L, initialDelay = 90000L)
    public void processRetryQueue() {
        List<IntegrationSyncLog> due;
        try {
            due = logs.findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                    IntegrationSyncLog.FAILED, Instant.now(), PageRequest.of(0, 20));
        } catch (Exception e) {
            return;
        }
        for (IntegrationSyncLog log : due) {
            try {
                if (log.getConnectionId() == null || log.getAction() == null
                        || !log.getAction().startsWith("event:")) {
                    log.setNextRetryAt(null);
                    logs.save(log);
                    continue;
                }
                Tenant tenant = tenants.findById(log.getTenantId()).orElse(null);
                IntegrationConnection c = connections.findByIdAndTenantId(
                        log.getConnectionId(), log.getTenantId()).orElse(null);
                log.setNextRetryAt(null);
                logs.save(log);
                if (tenant == null || c == null || !c.isEnabled()) continue;
                int attempt = (log.getAttemptCount() == null ? 1 : log.getAttemptCount().intValue()) + 1;
                String event = log.getAction().substring("event:".length());
                Map<String, Object> payload = parseMap(log.getPayloadJson());
                if (isConversionProvider(c.getProvider())) {
                    Map<String, Object> data = payload.get("data") instanceof Map
                            ? castMap(payload.get("data")) : payload;
                    deliverConversion(tenant, c, event, data, attempt);
                } else {
                    deliverEvent(tenant, c, event, payload, attempt);
                }
            } catch (Exception ignored) {
                // One bad row must not block the queue; its failure is logged by deliver*.
            }
        }
    }

    static Instant nextRetryFor(int attempt) {
        if (attempt >= MAX_ATTEMPTS) return null;
        long minutes = RETRY_BACKOFF_MINUTES[Math.min(attempt - 1, RETRY_BACKOFF_MINUTES.length - 1)];
        return Instant.now().plusSeconds(minutes * 60L);
    }

    private Map<String, Object> runAction(Tenant tenant, IntegrationConnection c, String action, String payloadJson) {
        List<String> missing = missingConfig(c);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (!missing.isEmpty()) {
            String msg = "Not configured yet — missing: " + String.join(", ", missing);
            c.setStatus(IntegrationConnection.NOT_CONNECTED);
            c.setLastError(msg);
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            addLog(tenant.getId(), c, "test".equals(action) ? "test" : "sync", action,
                    IntegrationSyncLog.FAILED, msg, 0, payloadJson);
            out.put("ok", Boolean.FALSE);
            out.put("message", msg);
            out.put("missing", missing);
            out.put("connection", connectionView(c));
            return out;
        }
        try {
            int count = dispatch(tenant, c, action);
            Instant now = Instant.now();
            c.setStatus(IntegrationConnection.CONNECTED);
            c.setLastError(null);
            if ("test".equals(action)) c.setLastTestAt(now); else c.setLastSyncAt(now);
            c.setUpdatedAt(now);
            connections.save(c);
            String msg = "test".equals(action) ? "Connection test succeeded"
                    : action + " completed: " + count + " record(s)";
            addLog(tenant.getId(), c, "test".equals(action) ? "test" : "sync", action,
                    IntegrationSyncLog.SUCCESS, msg, count, payloadJson);
            out.put("ok", Boolean.TRUE);
            out.put("message", msg);
            out.put("recordCount", Integer.valueOf(count));
        } catch (Exception e) {
            String msg = friendlyError(e);
            c.setStatus(IntegrationConnection.ERROR);
            c.setLastError(msg);
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            addLog(tenant.getId(), c, "test".equals(action) ? "test" : "sync", action,
                    IntegrationSyncLog.FAILED, msg, 0, payloadJson);
            out.put("ok", Boolean.FALSE);
            out.put("message", msg);
        }
        out.put("connection", connectionView(c));
        return out;
    }

    private int dispatch(Tenant tenant, IntegrationConnection c, String action) {
        String p = c.getProvider();
        if (IntegrationConnection.GOOGLE_SHEETS.equals(p)) {
            if ("test".equals(action)) { sheetsGet(c, ""); return 0; }
            if ("export_leads".equals(action)) return sheetsExport(tenant, c, true);
            if ("export_bookings".equals(action)) return sheetsExport(tenant, c, false);
            if ("import_leads".equals(action)) return sheetsImportLeads(tenant, c);
            if ("sync_all".equals(action)) return sheetsExport(tenant, c, true) + sheetsExport(tenant, c, false);
        } else if (IntegrationConnection.SHOPIFY.equals(p)) {
            if ("test".equals(action)) { shopifyGet(c, "shop.json"); return 0; }
            int n = 0;
            if ("sync_orders".equals(action) || "sync_all".equals(action)) n += shopifySync(tenant, c, "order", "orders.json?limit=50&status=any", "orders");
            if ("sync_products".equals(action) || "sync_all".equals(action)) n += shopifySync(tenant, c, "product", "products.json?limit=50", "products");
            if ("sync_customers".equals(action) || "sync_all".equals(action)) n += shopifySync(tenant, c, "customer", "customers.json?limit=50", "customers");
            if (n == 0 && !"sync_all".equals(action) && !action.startsWith("sync_")) throw unknown(action);
            return n;
        } else if (IntegrationConnection.WOOCOMMERCE.equals(p)) {
            if ("test".equals(action)) { wooGet(c, "system_status"); return 0; }
            int n = 0;
            if ("sync_orders".equals(action) || "sync_all".equals(action)) n += wooSync(tenant, c, "order", "orders?per_page=50");
            if ("sync_products".equals(action) || "sync_all".equals(action)) n += wooSync(tenant, c, "product", "products?per_page=50");
            if ("sync_customers".equals(action) || "sync_all".equals(action)) n += wooSync(tenant, c, "customer", "customers?per_page=50");
            if (!action.startsWith("sync_")) throw unknown(action);
            return n;
        } else if (IntegrationConnection.HUBSPOT.equals(p)) {
            if ("test".equals(action)) { hubspotGet(c, "contacts?limit=1"); return 0; }
            int n = 0;
            if ("sync_contacts".equals(action) || "sync_all".equals(action)) n += hubspotSync(tenant, c, "contact", "contacts?limit=50&properties=firstname,lastname,email,phone");
            if ("sync_deals".equals(action) || "sync_all".equals(action)) n += hubspotSync(tenant, c, "deal", "deals?limit=50&properties=dealname,amount,dealstage,pipeline");
            if (!action.startsWith("sync_")) throw unknown(action);
            return n;
        } else if (isWebhookProvider(p)) {
            if ("test".equals(action) || "send_test".equals(action)) {
                Map<String, Object> payload = eventPayload(tenant, "test.ping",
                        Collections.<String, Object>singletonMap("message", "AntcoreAI test ping"));
                Map<String, Object> r = deliverEvent(tenant, c, "test.ping", payload);
                if (!Boolean.TRUE.equals(r.get("ok"))) throw new IllegalStateException(String.valueOf(r.get("message")));
                return 1;
            }
        } else if (isConversionProvider(p)) {
            if ("test".equals(action) || "send_test".equals(action)) {
                Map<String, Object> data = new LinkedHashMap<String, Object>();
                data.put("test", Boolean.TRUE);
                data.put("message", "AntcoreAI test conversion");
                Map<String, Object> r = deliverConversion(tenant, c, "lead.created", data, 1);
                if (!Boolean.TRUE.equals(r.get("ok"))) throw new IllegalStateException(String.valueOf(r.get("message")));
                return 1;
            }
        }
        throw unknown(action);
    }

    private IllegalArgumentException unknown(String action) {
        return new IllegalArgumentException("Unknown action for this provider: " + action);
    }

    // ------------------------------------------------------------------ Google Sheets
    private String spreadsheetId(IntegrationConnection c) {
        String id = str(parseMap(c.getConfigJson()), "spreadsheetId");
        return notBlank(id) ? id.trim() : trim(props.getGoogleSheetsSpreadsheetId());
    }

    private String sheetsToken(IntegrationConnection c) {
        String accessToken = secretValue(c, "accessToken");
        if (notBlank(accessToken)) return accessToken.trim();
        String saJson = secretValue(c, "serviceAccountJson");
        if (!notBlank(saJson)) saJson = props.getGoogleSheetsServiceAccountJson();
        if (!notBlank(saJson)) throw new IllegalStateException(
                "Google Sheets not configured: add a service account JSON (share the sheet with its client_email) or an OAuth access token.");
        return serviceAccountToken(saJson);
    }

    /** OAuth2 JWT-bearer flow for a Google service account (RS256), scope spreadsheets. */
    String serviceAccountToken(String saJson) {
        try {
            Map<String, Object> sa = parseMap(saJson);
            String email = str(sa, "client_email");
            String pem = str(sa, "private_key");
            if (!notBlank(email) || !notBlank(pem)) {
                throw new IllegalArgumentException("Service account JSON must contain client_email and private_key");
            }
            long now = System.currentTimeMillis() / 1000L;
            String header = b64url(writeJson(Collections.singletonMap("alg", "RS256")).getBytes(StandardCharsets.UTF_8));
            Map<String, Object> claims = new LinkedHashMap<String, Object>();
            claims.put("iss", email);
            claims.put("scope", "https://www.googleapis.com/auth/spreadsheets");
            claims.put("aud", "https://oauth2.googleapis.com/token");
            claims.put("iat", Long.valueOf(now));
            claims.put("exp", Long.valueOf(now + 3600));
            String unsigned = header + "." + b64url(writeJson(claims).getBytes(StandardCharsets.UTF_8));
            String keyBody = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", "");
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(
                    new PKCS8EncodedKeySpec(Base64.getDecoder().decode(keyBody)));
            Signature sig = Signature.getInstance("SHA256withRSA");
            sig.initSign(key);
            sig.update(unsigned.getBytes(StandardCharsets.UTF_8));
            String jwt = unsigned + "." + b64url(sig.sign());
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            String body = "grant_type=" + java.net.URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", "UTF-8")
                    + "&assertion=" + java.net.URLEncoder.encode(jwt, "UTF-8");
            ResponseEntity<Map> resp = http.exchange("https://oauth2.googleapis.com/token",
                    HttpMethod.POST, new HttpEntity<String>(body, h), Map.class);
            Object token = resp.getBody() == null ? null : resp.getBody().get("access_token");
            if (token == null) throw new IllegalStateException("Google did not return an access token for the service account");
            return String.valueOf(token);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Google service account auth failed: " + friendlyError(e));
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sheetsGet(IntegrationConnection c, String suffix) {
        HttpHeaders h = bearer(sheetsToken(c));
        ResponseEntity<Map> resp = http.exchange(
                "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId(c) + suffix,
                HttpMethod.GET, new HttpEntity<Void>(h), Map.class);
        return resp.getBody() == null ? Collections.<String, Object>emptyMap() : resp.getBody();
    }

    private void ensureSheetTab(IntegrationConnection c, String tab) {
        Map<String, Object> meta = sheetsGet(c, "?fields=sheets.properties.title");
        Object sheets = meta.get("sheets");
        if (sheets instanceof List) {
            for (Object s : (List<?>) sheets) {
                if (s instanceof Map) {
                    Object p = ((Map<?, ?>) s).get("properties");
                    if (p instanceof Map && tab.equals(String.valueOf(((Map<?, ?>) p).get("title")))) return;
                }
            }
        }
        Map<String, Object> add = new LinkedHashMap<String, Object>();
        Map<String, Object> req = new LinkedHashMap<String, Object>();
        req.put("addSheet", Collections.singletonMap("properties", Collections.singletonMap("title", tab)));
        add.put("requests", Collections.singletonList(req));
        http.exchange("https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId(c) + ":batchUpdate",
                HttpMethod.POST, new HttpEntity<String>(writeJson(add), jsonHeaders(sheetsToken(c))), Map.class);
    }

    private int sheetsExport(Tenant tenant, IntegrationConnection c, boolean leadsExport) {
        Map<String, Object> cfg = parseMap(c.getConfigJson());
        String tab = str(cfg, leadsExport ? "leadsSheet" : "bookingsSheet");
        if (!notBlank(tab)) tab = leadsExport ? "Leads" : "Bookings";
        ensureSheetTab(c, tab);
        List<List<Object>> rows = new ArrayList<List<Object>>();
        if (leadsExport) {
            rows.add(row("id", "name", "phone", "status", "interest", "channel", "preferred_day", "preferred_time", "created_at",
                    "ad_platform", "ad_id", "ad_campaign", "utm_source", "utm_medium", "utm_campaign", "referral_source"));
            for (Lead l : leads.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
                rows.add(row(l.getId(), l.getName(), l.getPhone(), l.getStatus() == null ? "" : l.getStatus().name(),
                        l.getInterestTreatment(), l.getChannel(), l.getPreferredDay(), l.getPreferredTime(),
                        l.getCreatedAt() == null ? "" : l.getCreatedAt().toString(),
                        l.getAdPlatform(), l.getAdId(), l.getAdCampaign(), l.getUtmSource(), l.getUtmMedium(),
                        l.getUtmCampaign(), l.getReferralSource()));
                if (rows.size() > 1000) break;
            }
        } else {
            rows.add(row("id", "name", "phone", "treatment", "status", "preferred_date", "preferred_time", "slot_start", "created_at"));
            for (BookingRequest b : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                rows.add(row(b.getId(), b.getName(), b.getPhone(), b.getTreatment(), b.getStatus(),
                        b.getPreferredDate(), b.getPreferredTime(),
                        b.getSlotStart() == null ? "" : b.getSlotStart().toString(),
                        b.getCreatedAt() == null ? "" : b.getCreatedAt().toString()));
                if (rows.size() > 1000) break;
            }
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("range", tab + "!A1");
        body.put("majorDimension", "ROWS");
        body.put("values", rows);
        String url;
        try {
            url = "https://sheets.googleapis.com/v4/spreadsheets/" + spreadsheetId(c)
                    + "/values/" + java.net.URLEncoder.encode(tab + "!A1", "UTF-8").replace("+", "%20")
                    + "?valueInputOption=RAW";
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e.getMessage());
        }
        http.exchange(url, HttpMethod.PUT,
                new HttpEntity<String>(writeJson(body), jsonHeaders(sheetsToken(c))), Map.class);
        return rows.size() - 1;
    }

    @SuppressWarnings("unchecked")
    private int sheetsImportLeads(Tenant tenant, IntegrationConnection c) {
        Map<String, Object> cfg = parseMap(c.getConfigJson());
        String tab = str(cfg, "leadsSheet");
        if (!notBlank(tab)) tab = "Leads";
        String range;
        try {
            range = java.net.URLEncoder.encode(tab + "!A1:Z1000", "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e.getMessage()); }
        Map<String, Object> resp = sheetsGet(c, "/values/" + range);
        Object values = resp.get("values");
        if (!(values instanceof List) || ((List<?>) values).isEmpty()) return 0;
        List<?> rows = (List<?>) values;
        Map<String, Integer> col = new HashMap<String, Integer>();
        Object head = rows.get(0);
        if (head instanceof List) {
            List<?> h = (List<?>) head;
            for (int i = 0; i < h.size(); i++) col.put(String.valueOf(h.get(i)).trim().toLowerCase(), Integer.valueOf(i));
        }
        int created = 0;
        for (int i = 1; i < rows.size(); i++) {
            if (!(rows.get(i) instanceof List)) continue;
            List<?> r = (List<?>) rows.get(i);
            String name = cell(r, col, "name");
            String phone = cell(r, col, "phone");
            String email = cell(r, col, "email");
            if (!notBlank(phone) && !notBlank(email)) continue;
            Map<String, Object> attr = new LinkedHashMap<String, Object>();
            attr.put("utm_source", cell(r, col, "utm_source"));
            attr.put("utm_medium", cell(r, col, "utm_medium"));
            attr.put("utm_campaign", cell(r, col, "utm_campaign"));
            attr.put("ad_id", cell(r, col, "ad_id"));
            attr.put("ad_campaign", cell(r, col, "ad_campaign"));
            if (upsertLead(tenant, "google_sheets", name, phone, email,
                    cell(r, col, "interest"), attr)) created++;
        }
        return created;
    }

    private String cell(List<?> row, Map<String, Integer> col, String key) {
        Integer i = col.get(key);
        if (i == null || i.intValue() >= row.size() || row.get(i.intValue()) == null) return "";
        return String.valueOf(row.get(i.intValue())).trim();
    }

    // ------------------------------------------------------------------ Shopify / Woo / HubSpot
    @SuppressWarnings("unchecked")
    private Map<String, Object> shopifyGet(IntegrationConnection c, String path) {
        String domain = str(parseMap(c.getConfigJson()), "shopDomain");
        HttpHeaders h = new HttpHeaders();
        h.set("X-Shopify-Access-Token", secretValue(c, "accessToken").trim());
        ResponseEntity<Map> resp = http.exchange("https://" + domain + "/admin/api/2024-10/" + path,
                HttpMethod.GET, new HttpEntity<Void>(h), Map.class);
        return resp.getBody() == null ? Collections.<String, Object>emptyMap() : resp.getBody();
    }

    private int shopifySync(Tenant tenant, IntegrationConnection c, String kind, String path, String key) {
        Object list = shopifyGet(c, path).get(key);
        int n = 0;
        if (list instanceof List) {
            for (Object o : (List<?>) list) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> m = (Map<?, ?>) o;
                String title = firstNonBlank(m, "title", "name", "email", "order_number");
                upsertRecord(tenant, c.getProvider(), kind, String.valueOf(m.get("id")),
                        ("order".equals(kind) ? "Order " : "") + title, summarize(m));
                n++;
            }
        }
        return n;
    }

    private Object wooGet(IntegrationConnection c, String path) {
        String site = str(parseMap(c.getConfigJson()), "siteUrl");
        HttpHeaders h = new HttpHeaders();
        String basic = Base64.getEncoder().encodeToString(
                (secretValue(c, "consumerKey").trim() + ":" + secretValue(c, "consumerSecret").trim())
                        .getBytes(StandardCharsets.UTF_8));
        h.set("Authorization", "Basic " + basic);
        ResponseEntity<Object> resp = http.exchange(site + "/wp-json/wc/v3/" + path,
                HttpMethod.GET, new HttpEntity<Void>(h), Object.class);
        return resp.getBody();
    }

    private int wooSync(Tenant tenant, IntegrationConnection c, String kind, String path) {
        Object body = wooGet(c, path);
        int n = 0;
        if (body instanceof List) {
            for (Object o : (List<?>) body) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> m = (Map<?, ?>) o;
                String title = firstNonBlank(m, "name", "number", "email");
                if ("customer".equals(kind)) {
                    title = (str(m, "first_name") + " " + str(m, "last_name")).trim();
                    if (!notBlank(title)) title = str(m, "email");
                }
                upsertRecord(tenant, c.getProvider(), kind, String.valueOf(m.get("id")),
                        ("order".equals(kind) ? "Order " : "") + title, summarize(m));
                n++;
            }
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> hubspotGet(IntegrationConnection c, String path) {
        HttpHeaders h = bearer(secretValue(c, "accessToken").trim());
        ResponseEntity<Map> resp = http.exchange("https://api.hubapi.com/crm/v3/objects/" + path,
                HttpMethod.GET, new HttpEntity<Void>(h), Map.class);
        return resp.getBody() == null ? Collections.<String, Object>emptyMap() : resp.getBody();
    }

    private int hubspotSync(Tenant tenant, IntegrationConnection c, String kind, String path) {
        Object results = hubspotGet(c, path).get("results");
        int n = 0;
        if (results instanceof List) {
            for (Object o : (List<?>) results) {
                if (!(o instanceof Map)) continue;
                Map<?, ?> m = (Map<?, ?>) o;
                Map<?, ?> propsMap = m.get("properties") instanceof Map
                        ? (Map<?, ?>) m.get("properties") : Collections.emptyMap();
                String title;
                if ("contact".equals(kind)) {
                    title = (str(propsMap, "firstname") + " " + str(propsMap, "lastname")).trim();
                    if (!notBlank(title)) title = str(propsMap, "email");
                    upsertLead(tenant, "hubspot", title, str(propsMap, "phone"), str(propsMap, "email"), null);
                } else {
                    title = str(propsMap, "dealname");
                }
                upsertRecord(tenant, c.getProvider(), kind, String.valueOf(m.get("id")), title, summarize(propsMap));
                n++;
            }
        }
        return n;
    }

    private void upsertRecord(Tenant tenant, String provider, String kind, String externalId,
                              String title, Map<String, Object> summary) {
        IntegrationRecord r = records.findByTenantIdAndProviderAndKindAndExternalId(
                tenant.getId(), provider, kind, externalId).orElseGet(IntegrationRecord::new);
        r.setTenantId(tenant.getId());
        r.setProvider(provider);
        r.setKind(kind);
        r.setExternalId(externalId);
        r.setTitle(title == null ? "" : (title.length() > 255 ? title.substring(0, 255) : title));
        r.setSummaryJson(writeJson(summary));
        r.setSyncedAt(Instant.now());
        records.save(r);
    }

    /** Keep a small, non-secret summary — never dump whole external payloads. */
    private Map<String, Object> summarize(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String[] keys = {"id", "name", "title", "email", "phone", "total", "total_price", "currency",
                "status", "financial_status", "fulfillment_status", "amount", "dealstage",
                "firstname", "lastname", "dealname", "created_at", "date_created", "createdAt"};
        for (String k : keys) if (m.get(k) != null) out.put(k, m.get(k));
        return out;
    }

    /** First-touch ad attribution: only fills blanks, never overwrites an earlier touch. */
    public static boolean applyAttribution(Lead lead, Map<String, Object> data) {
        if (lead == null || data == null) return false;
        boolean changed = false;
        changed |= fillAttr(lead, "adPlatform", firstNonBlankStatic(data, "ad_platform", "adPlatform", "platform"));
        changed |= fillAttr(lead, "adId", firstNonBlankStatic(data, "ad_id", "adId", "source_id"));
        changed |= fillAttr(lead, "adCampaign", firstNonBlankStatic(data, "ad_campaign", "adCampaign", "campaign_name", "headline"));
        changed |= fillAttr(lead, "clickId", firstNonBlankStatic(data, "ctwa_clid", "click_id", "clickId", "fbclid", "ttclid", "gclid"));
        changed |= fillAttr(lead, "utmSource", firstNonBlankStatic(data, "utm_source", "utmSource"));
        changed |= fillAttr(lead, "utmMedium", firstNonBlankStatic(data, "utm_medium", "utmMedium"));
        changed |= fillAttr(lead, "utmCampaign", firstNonBlankStatic(data, "utm_campaign", "utmCampaign"));
        if (changed && lead.getAttributionAt() == null) lead.setAttributionAt(Instant.now());
        return changed;
    }

    private static boolean fillAttr(Lead lead, String field, String value) {
        if (!notBlank(value)) return false;
        String v = value.trim();
        if ("adPlatform".equals(field) && !notBlank(lead.getAdPlatform())) { lead.setAdPlatform(clip(v, 32)); return true; }
        if ("adId".equals(field) && !notBlank(lead.getAdId())) { lead.setAdId(clip(v, 128)); return true; }
        if ("adCampaign".equals(field) && !notBlank(lead.getAdCampaign())) { lead.setAdCampaign(clip(v, 255)); return true; }
        if ("clickId".equals(field) && !notBlank(lead.getClickId())) { lead.setClickId(clip(v, 512)); return true; }
        if ("utmSource".equals(field) && !notBlank(lead.getUtmSource())) { lead.setUtmSource(clip(v, 128)); return true; }
        if ("utmMedium".equals(field) && !notBlank(lead.getUtmMedium())) { lead.setUtmMedium(clip(v, 128)); return true; }
        if ("utmCampaign".equals(field) && !notBlank(lead.getUtmCampaign())) { lead.setUtmCampaign(clip(v, 255)); return true; }
        return false;
    }

    static String clip(String v, int max) { return v == null ? null : (v.length() > max ? v.substring(0, max) : v); }

    static String firstNonBlankStatic(Map<?, ?> m, String... keys) {
        for (String k : keys) if (notBlank(str(m, k))) return str(m, k).trim();
        return "";
    }

    public static Map<String, Object> attributionOf(Lead lead) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        if (lead == null) return m;
        if (notBlank(lead.getAdPlatform())) m.put("ad_platform", lead.getAdPlatform());
        if (notBlank(lead.getAdId())) m.put("ad_id", lead.getAdId());
        if (notBlank(lead.getAdCampaign())) m.put("ad_campaign", lead.getAdCampaign());
        if (notBlank(lead.getClickId())) m.put("click_id", lead.getClickId());
        if (notBlank(lead.getUtmSource())) m.put("utm_source", lead.getUtmSource());
        if (notBlank(lead.getUtmMedium())) m.put("utm_medium", lead.getUtmMedium());
        if (notBlank(lead.getUtmCampaign())) m.put("utm_campaign", lead.getUtmCampaign());
        if (notBlank(lead.getReferralSource())) m.put("referral_source", lead.getReferralSource());
        if (notBlank(lead.getCampaign())) m.put("campaign", lead.getCampaign());
        return m;
    }

    static boolean isAttributed(Lead lead) {
        return lead != null && (notBlank(lead.getAdId()) || notBlank(lead.getClickId())
                || notBlank(lead.getUtmSource()) || notBlank(lead.getUtmCampaign())
                || notBlank(lead.getAdCampaign()));
    }

    /** Create a CRM lead if this phone/email is new for the tenant. Returns true when created. */
    public boolean upsertLead(Tenant tenant, String source, String name, String phone,
                              String email, String interest) {
        return upsertLead(tenant, source, name, phone, email, interest, null);
    }

    public boolean upsertLead(Tenant tenant, String source, String name, String phone,
                              String email, String interest, Map<String, Object> attribution) {
        String key = notBlank(phone) ? phone.replaceAll("[^0-9+]", "") : trim(email).toLowerCase();
        if (!notBlank(key)) return false;
        String waUser = "int:" + source + ":" + key;
        if (waUser.length() > 64) waUser = waUser.substring(0, 64);
        java.util.Optional<Lead> existing = leads.findByTenantIdAndWaUser(tenant.getId(), waUser);
        if (existing.isPresent()) {
            if (applyAttribution(existing.get(), attribution)) leads.save(existing.get());
            return false;
        }
        Lead lead = new Lead();
        lead.setTenantId(tenant.getId());
        lead.setWaUser(waUser);
        lead.setName(trim(name));
        lead.setPhone(trim(phone));
        lead.setStatus(LeadStatus.NEW);
        lead.setInterestTreatment(trim(interest));
        lead.setChannel(source.length() > 16 ? source.substring(0, 16) : source);
        lead.setReferralSource(source);
        if (notBlank(email)) lead.setEmail(trim(email));
        applyAttribution(lead, attribution);
        lead.setLastMessageAt(Instant.now());
        leads.save(lead);
        return true;
    }

    // ------------------------------------------------------------------ outbound webhooks / Zapier / Make + conversions
    public Map<String, Object> eventPayload(Tenant tenant, String event, Map<String, Object> data) {
        Map<String, Object> p = new LinkedHashMap<String, Object>();
        p.put("event", event);
        p.put("eventId", eventIdFor(event, data));
        p.put("company", tenant.getCode());
        p.put("sentAt", Instant.now().toString());
        p.put("data", data == null ? Collections.emptyMap() : data);
        return p;
    }

    /** Deterministic per entity+event so retries/replays dedupe at the receiver. */
    static String eventIdFor(String event, Map<String, Object> data) {
        if (data != null) {
            if (notBlank(str(data, "eventKey"))) return "antcore-" + event + "-" + str(data, "eventKey").trim();
            for (String k : Arrays.asList("paymentId", "bookingId", "leadId", "id")) {
                Object v = data.get(k);
                if (v != null && notBlank(String.valueOf(v))) {
                    return "antcore-" + event + "-" + String.valueOf(v).trim();
                }
            }
            if (Boolean.TRUE.equals(data.get("test"))) return "antcore-test-" + System.currentTimeMillis();
        }
        return "antcore-" + event + "-" + java.util.UUID.randomUUID().toString();
    }

    private boolean subscribed(IntegrationConnection c, String event) {
        String events = str(parseMap(c.getConfigJson()), "events");
        return !notBlank(events) || "*".equals(events.trim())
                || Arrays.asList(events.split("\\s*,\\s*")).contains(event);
    }

    /** Fan an event out to enabled Zapier/Make/webhook + Meta/TikTok conversion connections. */
    @Transactional
    public int emitEvent(Tenant tenant, String event, Map<String, Object> data) {
        return emitEvent(tenant, event, data, null);
    }

    @Transactional
    public int emitEvent(Tenant tenant, String event, Map<String, Object> data, Long excludeConnectionId) {
        int delivered = 0;
        List<String> providers = new ArrayList<String>(WEBHOOK_PROVIDERS);
        providers.addAll(CONVERSION_PROVIDERS);
        List<IntegrationConnection> targets = connections.findByTenantIdAndProviderInAndEnabledTrue(
                tenant.getId(), providers);
        for (IntegrationConnection c : targets) {
            if (excludeConnectionId != null && excludeConnectionId.equals(c.getId())) continue;
            if (!subscribed(c, event)) continue;
            if (!missingConfig(c).isEmpty()) continue; // not configured: honest skip, no fake log success
            Map<String, Object> r = isConversionProvider(c.getProvider())
                    ? deliverConversion(tenant, c, event, data, 1)
                    : deliverEvent(tenant, c, event, eventPayload(tenant, event, data), 1);
            if (Boolean.TRUE.equals(r.get("ok"))) delivered++;
        }
        return delivered;
    }

    /** Async so a slow/hanging receiver (60s HTTP timeout) never stalls booking/payment/handover. */
    private final java.util.concurrent.ExecutorService emitExecutor =
            java.util.concurrent.Executors.newFixedThreadPool(4, r -> {
                Thread th = new Thread(r, "integration-emit");
                th.setDaemon(true);
                return th;
            });

    /** Best-effort emit for hot paths (booking/payment/handover): never breaks the main flow. */
    public void emitQuietly(final Tenant tenant, final String event, final Map<String, Object> data) {
        if (tenant == null) return;
        try {
            emitExecutor.execute(() -> {
                try {
                    emitEvent(tenant, event, data);
                } catch (Exception ignored) {
                    // Delivery failures are already in the sync log + retry queue.
                }
            });
        } catch (Exception ignored) {
            // Queue full/shutdown: main flow still wins.
        }
    }

    public Map<String, Object> deliverEvent(Tenant tenant, IntegrationConnection c,
                                            String event, Map<String, Object> payload) {
        return deliverEvent(tenant, c, event, payload, 1);
    }

    /** Signed POST: X-Antcore-Signature: sha256=<hmac hex of raw body>. Failed = retry queue. */
    @Transactional
    public Map<String, Object> deliverEvent(Tenant tenant, IntegrationConnection c,
                                            String event, Map<String, Object> payload, int attempt) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String url = str(parseMap(c.getConfigJson()), "webhookUrl");
        String body = writeJson(payload);
        String eventId = payload == null ? null : str(payload, "eventId");
        try {
            if (!notBlank(url)) throw new IllegalStateException("Webhook URL is not configured");
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.APPLICATION_JSON);
            h.set("X-Antcore-Event", event);
            if (notBlank(eventId)) h.set("X-Antcore-Event-Id", eventId);
            h.set("X-Antcore-Attempt", String.valueOf(attempt));
            String secret = decryptOrEmpty(c.getWebhookSecretEncrypted());
            if (notBlank(secret)) h.set("X-Antcore-Signature", "sha256=" + hmacHex(secret, body));
            ResponseEntity<String> resp = http.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body, h), String.class);
            c.setStatus(IntegrationConnection.CONNECTED);
            c.setLastError(null);
            c.setLastSyncAt(Instant.now());
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            addLog(tenant.getId(), c, "outbound", "event:" + event, IntegrationSyncLog.SUCCESS,
                    "Delivered to " + hostOf(url) + " (HTTP " + resp.getStatusCodeValue()
                            + ", attempt " + attempt + ")", 1, body, attempt, null, eventId);
            out.put("ok", Boolean.TRUE);
            out.put("message", "Delivered (HTTP " + resp.getStatusCodeValue() + ")");
        } catch (Exception e) {
            String msg = friendlyError(e);
            c.setStatus(IntegrationConnection.ERROR);
            c.setLastError(msg);
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            Instant retryAt = "test.ping".equals(event) ? null : nextRetryFor(attempt);
            addLog(tenant.getId(), c, "outbound", "event:" + event, IntegrationSyncLog.FAILED,
                    msg + (retryAt == null ? " (no more auto-retries)" : " (auto-retry queued)"),
                    0, body, attempt, retryAt, eventId);
            out.put("ok", Boolean.FALSE);
            out.put("message", msg);
            out.put("nextRetryAt", retryAt == null ? null : retryAt.toString());
        }
        out.put("connection", connectionView(c));
        return out;
    }

    // ------------------------------------------------------------------ Meta CAPI / TikTok Events
    static String metaEventName(String event) {
        if ("lead.created".equals(event)) return "Lead";
        if ("booking.created".equals(event) || "booking.confirmed".equals(event)) return "Schedule";
        if ("payment.paid".equals(event)) return "Purchase";
        if ("handover.created".equals(event)) return "Contact";
        return "Lead";
    }

    static String tiktokEventName(String event) {
        if ("lead.created".equals(event)) return "SubmitForm";
        if ("booking.created".equals(event) || "booking.confirmed".equals(event)) return "Schedule";
        if ("payment.paid".equals(event)) return "CompletePayment";
        if ("handover.created".equals(event)) return "Contact";
        return "SubmitForm";
    }

    private String conversionToken(IntegrationConnection c) {
        String token = secretValue(c, "accessToken");
        if (notBlank(token)) return token.trim();
        return IntegrationConnection.META_CAPI.equals(c.getProvider())
                ? trim(props.getMetaCapiAccessToken()) : trim(props.getTiktokAccessToken());
    }

    /** Hashed user_data only (SHA-256) + click id; raw phone/email never leave in conversion payloads. */
    Map<String, Object> metaUserData(Map<String, Object> data) {
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        String phone = firstNonBlankStatic(data, "phone");
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.startsWith("0")) digits = "60" + digits.substring(1);
        if (!digits.isEmpty()) user.put("ph", Collections.singletonList(sha256Hex(digits)));
        String email = firstNonBlankStatic(data, "email").toLowerCase();
        if (!email.isEmpty()) user.put("em", Collections.singletonList(sha256Hex(email)));
        String leadId = firstNonBlankStatic(data, "leadId", "id");
        if (!leadId.isEmpty()) user.put("external_id", Collections.singletonList(sha256Hex("lead:" + leadId)));
        String clickId = firstNonBlankStatic(data, "click_id", "ctwa_clid");
        if (!clickId.isEmpty()) user.put("ctwa_clid", clickId);
        return user;
    }

    Map<String, Object> metaPayload(IntegrationConnection c, String event, Map<String, Object> data) {
        Map<String, Object> ev = new LinkedHashMap<String, Object>();
        ev.put("event_name", metaEventName(event));
        ev.put("event_time", Long.valueOf(Instant.now().getEpochSecond()));
        ev.put("event_id", eventIdFor(event, data));
        String clickId = firstNonBlankStatic(data, "click_id", "ctwa_clid");
        String channel = firstNonBlankStatic(data, "channel");
        if (!clickId.isEmpty() && ("whatsapp".equalsIgnoreCase(channel) || channel.isEmpty())) {
            ev.put("action_source", "business_messaging");
            ev.put("messaging_channel", "whatsapp");
        } else {
            ev.put("action_source", "system_generated");
        }
        ev.put("user_data", metaUserData(data));
        Map<String, Object> custom = new LinkedHashMap<String, Object>();
        custom.put("lead_event_source", "AntcoreAI");
        custom.put("event_source", "crm");
        if (data.get("value") instanceof Number) custom.put("value", data.get("value"));
        if (notBlank(str(data, "currency"))) custom.put("currency", str(data, "currency"));
        if (notBlank(str(data, "treatment"))) custom.put("content_name", str(data, "treatment"));
        if (Boolean.TRUE.equals(data.get("test"))) custom.put("test", Boolean.TRUE);
        ev.put("custom_data", custom);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", Collections.singletonList(ev));
        String testCode = str(parseMap(c.getConfigJson()), "testEventCode");
        if (notBlank(testCode)) body.put("test_event_code", testCode.trim());
        return body;
    }

    Map<String, Object> tiktokPayload(IntegrationConnection c, String event, Map<String, Object> data) {
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        String digits = firstNonBlankStatic(data, "phone").replaceAll("[^0-9]", "");
        if (digits.startsWith("0")) digits = "60" + digits.substring(1);
        if (!digits.isEmpty()) user.put("phone", sha256Hex("+" + digits));
        String email = firstNonBlankStatic(data, "email").toLowerCase();
        if (!email.isEmpty()) user.put("email", sha256Hex(email));
        String leadId = firstNonBlankStatic(data, "leadId", "id");
        if (!leadId.isEmpty()) user.put("external_id", sha256Hex("lead:" + leadId));
        String ttclid = firstNonBlankStatic(data, "click_id", "ttclid");
        if (!ttclid.isEmpty()) user.put("ttclid", ttclid);
        Map<String, Object> propsMap = new LinkedHashMap<String, Object>();
        if (data.get("value") instanceof Number) propsMap.put("value", data.get("value"));
        if (notBlank(str(data, "currency"))) propsMap.put("currency", str(data, "currency"));
        if (notBlank(str(data, "treatment"))) propsMap.put("content_name", str(data, "treatment"));
        Map<String, Object> ev = new LinkedHashMap<String, Object>();
        ev.put("event", tiktokEventName(event));
        ev.put("event_time", Long.valueOf(Instant.now().getEpochSecond()));
        ev.put("event_id", eventIdFor(event, data));
        ev.put("user", user);
        ev.put("properties", propsMap);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("event_source", "crm");
        String pixel = str(parseMap(c.getConfigJson()), "pixelCode");
        body.put("event_source_id", notBlank(pixel) ? pixel.trim() : trim(props.getTiktokPixelCode()));
        body.put("data", Collections.singletonList(ev));
        String testCode = str(parseMap(c.getConfigJson()), "testEventCode");
        if (notBlank(testCode)) body.put("test_event_code", testCode.trim());
        return body;
    }

    /** Send one server conversion event. Stored retry payload is the internal event, never the token. */
    @Transactional
    public Map<String, Object> deliverConversion(Tenant tenant, IntegrationConnection c,
                                                 String event, Map<String, Object> data, int attempt) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> safeData = data == null ? Collections.<String, Object>emptyMap() : data;
        String eventId = eventIdFor(event, safeData);
        String storedPayload = writeJson(eventPayload(tenant, event, safeData));
        try {
            List<String> missing = missingConfig(c);
            if (!missing.isEmpty()) {
                throw new IllegalStateException("Not configured yet — missing: " + String.join(", ", missing));
            }
            String token = conversionToken(c);
            int status;
            if (IntegrationConnection.META_CAPI.equals(c.getProvider())) {
                String dataset = str(parseMap(c.getConfigJson()), "datasetId");
                if (!notBlank(dataset)) dataset = trim(props.getMetaCapiDatasetId());
                Map<String, Object> body = metaPayload(c, event, safeData);
                body.put("access_token", token);
                HttpHeaders h = new HttpHeaders();
                h.setContentType(MediaType.APPLICATION_JSON);
                ResponseEntity<String> resp = http.exchange(
                        "https://graph.facebook.com/v21.0/" + dataset.trim() + "/events",
                        HttpMethod.POST, new HttpEntity<String>(writeJson(body), h), String.class);
                status = resp.getStatusCodeValue();
            } else {
                HttpHeaders h = new HttpHeaders();
                h.setContentType(MediaType.APPLICATION_JSON);
                h.set("Access-Token", token);
                ResponseEntity<String> resp = http.exchange(
                        "https://business-api.tiktok.com/open_api/v1.3/event/track/",
                        HttpMethod.POST, new HttpEntity<String>(writeJson(tiktokPayload(c, event, safeData)), h),
                        String.class);
                status = resp.getStatusCodeValue();
                String respBody = resp.getBody() == null ? "" : resp.getBody();
                if (respBody.contains("\"code\"") && !respBody.contains("\"code\":0")
                        && !respBody.contains("\"code\": 0")) {
                    throw new IllegalStateException("TikTok rejected the event: "
                            + (respBody.length() > 300 ? respBody.substring(0, 300) : respBody));
                }
            }
            c.setStatus(IntegrationConnection.CONNECTED);
            c.setLastError(null);
            c.setLastSyncAt(Instant.now());
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            addLog(tenant.getId(), c, "outbound", "event:" + event, IntegrationSyncLog.SUCCESS,
                    metaOrTiktokName(c, event) + " sent (HTTP " + status + ", attempt " + attempt + ")",
                    1, storedPayload, attempt, null, eventId);
            out.put("ok", Boolean.TRUE);
            out.put("message", metaOrTiktokName(c, event) + " sent (HTTP " + status + ")");
        } catch (Exception e) {
            String msg = friendlyError(e);
            c.setStatus(IntegrationConnection.ERROR);
            c.setLastError(msg);
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            Instant retryAt = Boolean.TRUE.equals(safeData.get("test")) ? null : nextRetryFor(attempt);
            addLog(tenant.getId(), c, "outbound", "event:" + event, IntegrationSyncLog.FAILED,
                    msg + (retryAt == null ? " (no more auto-retries)" : " (auto-retry queued)"),
                    0, storedPayload, attempt, retryAt, eventId);
            out.put("ok", Boolean.FALSE);
            out.put("message", msg);
            out.put("nextRetryAt", retryAt == null ? null : retryAt.toString());
        }
        out.put("connection", connectionView(c));
        return out;
    }

    private String metaOrTiktokName(IntegrationConnection c, String event) {
        return IntegrationConnection.META_CAPI.equals(c.getProvider())
                ? "Meta " + metaEventName(event) : "TikTok " + tiktokEventName(event);
    }

    // ------------------------------------------------------------------ recipes + attribution summary
    /** Zapier/Make starter recipes (ids only — the portal renders EN/MS/ZH steps). */
    public List<Map<String, Object>> recipes() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        out.add(recipe("lead_to_sheet", "lead.created"));
        out.add(recipe("booking_to_calendar", "booking.confirmed"));
        out.add(recipe("payment_to_invoice", "payment.paid"));
        out.add(recipe("handover_to_slack", "handover.created"));
        out.add(recipe("lead_to_crm", "lead.created"));
        return out;
    }

    private Map<String, Object> recipe(String id, String event) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", id);
        m.put("event", event);
        return m;
    }

    /** Honest funnel from stored rows only: attributed leads -> their bookings -> paid deposits. */
    public Map<String, Object> attributionSummary(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Lead> attributed = new ArrayList<Lead>();
        for (Lead l : leads.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (isAttributed(l)) attributed.add(l);
            if (attributed.size() >= 1000) break;
        }
        java.util.Set<Long> leadIds = new java.util.HashSet<Long>();
        java.util.Set<String> waUsers = new java.util.HashSet<String>();
        Map<String, Integer> byPlatform = new LinkedHashMap<String, Integer>();
        for (Lead l : attributed) {
            if (l.getId() != null) leadIds.add(l.getId());
            if (notBlank(l.getWaUser())) waUsers.add(l.getWaUser());
            String platform = notBlank(l.getAdPlatform()) ? l.getAdPlatform()
                    : (notBlank(l.getUtmSource()) ? l.getUtmSource() : "ad");
            Integer n = byPlatform.get(platform);
            byPlatform.put(platform, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
        }
        int bookingCount = 0;
        if (!attributed.isEmpty()) {
            for (BookingRequest b : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                if ((b.getLeadId() != null && leadIds.contains(b.getLeadId()))
                        || waUsers.contains(b.getWaUser())) bookingCount++;
                if (bookingCount >= 1000) break;
            }
        }
        int depositCount = 0;
        long depositSen = 0L;
        if (payments != null && !attributed.isEmpty()) {
            for (CustomerPayment pay : payments.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                boolean mine = (pay.getLeadId() != null && leadIds.contains(pay.getLeadId()))
                        || (pay.getWaUser() != null && waUsers.contains(pay.getWaUser()));
                if (mine && CustomerPayment.PAID.equals(pay.getStatus())
                        && CustomerPayment.DEPOSIT.equals(pay.getKind())) {
                    depositCount++;
                    depositSen += pay.netSen();
                }
            }
        }
        out.put("attributedLeads", Integer.valueOf(attributed.size()));
        out.put("bookings", Integer.valueOf(bookingCount));
        out.put("paidDeposits", Integer.valueOf(depositCount));
        out.put("paidDepositSen", Long.valueOf(depositSen));
        out.put("byPlatform", byPlatform);
        out.put("note", "Counts only leads with a captured ad/click/UTM touch. No touch captured = not counted, never guessed.");
        return out;
    }

    // ------------------------------------------------------------------ event data helpers (shared by hot paths)
    public static Map<String, Object> leadData(Lead lead) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        if (lead == null) return m;
        m.put("leadId", lead.getId());
        m.put("name", lead.getName());
        m.put("phone", lead.getPhone());
        m.put("email", lead.getEmail());
        m.put("channel", lead.getChannel());
        m.put("interest", lead.getInterestTreatment());
        m.putAll(attributionOf(lead));
        return m;
    }

    public static Map<String, Object> bookingData(BookingRequest booking, Lead lead) {
        Map<String, Object> m = leadData(lead);
        if (booking != null) {
            m.put("bookingId", booking.getId());
            if (m.get("leadId") == null) m.put("leadId", booking.getLeadId());
            m.put("name", booking.getName());
            m.put("phone", booking.getPhone());
            m.put("treatment", booking.getTreatment());
            m.put("status", booking.getStatus());
            m.put("preferredDate", booking.getPreferredDate());
            m.put("preferredTime", booking.getPreferredTime());
            m.put("slotStart", booking.getSlotStart() == null ? null : booking.getSlotStart().toString());
        }
        return m;
    }

    // ------------------------------------------------------------------ inbound webhook
    /**
     * Inbound from Zapier/webhook: verify HMAC signature (or shared-secret header),
     * then create a CRM lead. Unsigned/invalid calls are rejected and logged.
     */
    @Transactional
    public Map<String, Object> inbound(Long connectionId, String rawBody,
                                       String signatureHeader, String tokenHeader) {
        IntegrationConnection c = connections.findById(connectionId)
                .orElseThrow(() -> new IllegalArgumentException("Connection not found"));
        Tenant tenant = tenants.findById(c.getTenantId())
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        String secret = decryptOrEmpty(c.getWebhookSecretEncrypted());
        boolean ok = false;
        if (notBlank(secret) && notBlank(signatureHeader)) {
            String given = signatureHeader.trim().replaceFirst("^sha256=", "");
            ok = MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8),
                    hmacHex(secret, rawBody == null ? "" : rawBody).getBytes(StandardCharsets.UTF_8));
        }
        if (!ok && notBlank(secret) && notBlank(tokenHeader)) {
            ok = MessageDigest.isEqual(tokenHeader.trim().getBytes(StandardCharsets.UTF_8),
                    secret.getBytes(StandardCharsets.UTF_8));
        }
        if (!ok) {
            addLog(tenant.getId(), c, "inbound", "event:inbound", IntegrationSyncLog.FAILED,
                    "Rejected: missing/invalid signature", 0, null);
            throw new SecurityException("Invalid webhook signature");
        }
        Map<String, Object> payload = parseMap(rawBody);
        Map<String, Object> data = payload.get("data") instanceof Map
                ? castMap(payload.get("data")) : payload;
        boolean created = upsertLead(tenant, c.getProvider(),
                firstNonBlank(data, "name", "full_name", "firstname"),
                firstNonBlank(data, "phone", "mobile", "whatsapp"),
                str(data, "email"),
                firstNonBlank(data, "interest", "treatment", "message"), data);
        addLog(tenant.getId(), c, "inbound", "event:inbound", IntegrationSyncLog.SUCCESS,
                created ? "Lead created from inbound webhook" : "Inbound received (lead already existed)",
                created ? 1 : 0, null);
        if (created) {
            Map<String, Object> outData = new LinkedHashMap<String, Object>(data);
            outData.put("source", c.getProvider());
            emitEvent(tenant, "lead.created", outData, c.getId());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("leadCreated", Boolean.valueOf(created));
        return out;
    }

    // ------------------------------------------------------------------ public API keys
    @Transactional
    public Map<String, Object> createApiKey(Tenant tenant, Map<String, Object> body) {
        String name = trim(str(body, "name"));
        if (!notBlank(name)) throw new IllegalArgumentException("Give the key a name");
        List<String> scopes = new ArrayList<String>();
        Object in = body.get("scopes");
        if (in instanceof List) {
            for (Object o : (List<?>) in) {
                String s = String.valueOf(o).trim();
                if (SCOPES.contains(s) && !scopes.contains(s)) scopes.add(s);
            }
        }
        if (scopes.isEmpty()) throw new IllegalArgumentException("Pick at least one scope");
        int rate = 60;
        if (body.get("rateLimitPerMin") instanceof Number) {
            rate = Math.max(1, Math.min(600, ((Number) body.get("rateLimitPerMin")).intValue()));
        }
        String raw = "ak_live_" + randomToken(32);
        PublicApiKey k = new PublicApiKey();
        k.setTenantId(tenant.getId());
        k.setName(name);
        k.setPrefix(raw.substring(0, 16));
        k.setKeyHash(sha256Hex(raw));
        k.setScopes(String.join(",", scopes));
        k.setRateLimitPerMin(rate);
        k = apiKeys.save(k);
        Map<String, Object> out = apiKeyView(k);
        out.put("apiKeyOnce", raw);
        return out;
    }

    @Transactional
    public Map<String, Object> revokeApiKey(Tenant tenant, Long id) {
        PublicApiKey k = apiKeys.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("API key not found"));
        if (k.getRevokedAt() == null) {
            k.setRevokedAt(Instant.now());
            apiKeys.save(k);
        }
        return apiKeyView(k);
    }

    public Map<String, Object> apiKeyView(PublicApiKey k) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", k.getId());
        m.put("name", k.getName());
        m.put("prefix", k.getPrefix() + "…");
        m.put("scopes", Arrays.asList(k.getScopes().split(",")));
        m.put("rateLimitPerMin", Integer.valueOf(k.getRateLimitPerMin()));
        m.put("lastUsedAt", k.getLastUsedAt() == null ? null : k.getLastUsedAt().toString());
        m.put("revoked", Boolean.valueOf(k.getRevokedAt() != null));
        m.put("createdAt", k.getCreatedAt() == null ? null : k.getCreatedAt().toString());
        return m;
    }

    /** Authenticate a public API call: key hash lookup + scope + per-minute rate limit. */
    @Transactional
    public PublicApiKey authenticate(String rawKey, String requiredScope) {
        if (!notBlank(rawKey)) throw new SecurityException("Missing API key (X-Api-Key header)");
        PublicApiKey k = apiKeys.findByKeyHashAndRevokedAtIsNull(sha256Hex(rawKey.trim()))
                .orElseThrow(() -> new SecurityException("Invalid or revoked API key"));
        if (requiredScope != null && !Arrays.asList(k.getScopes().split(",")).contains(requiredScope)) {
            throw new SecurityException("API key is missing scope " + requiredScope);
        }
        long minute = System.currentTimeMillis() / 60000L;
        long[] window = rateWindows.computeIfAbsent(k.getId(), id -> new long[]{minute, 0});
        synchronized (window) {
            if (window[0] != minute) { window[0] = minute; window[1] = 0; }
            window[1]++;
            if (window[1] > k.getRateLimitPerMin()) {
                throw new RateLimitException("Rate limit exceeded: " + k.getRateLimitPerMin() + " requests/minute for this key");
            }
        }
        k.setLastUsedAt(Instant.now());
        apiKeys.save(k);
        return k;
    }

    public static class RateLimitException extends RuntimeException {
        public RateLimitException(String msg) { super(msg); }
    }

    public Tenant tenantOf(PublicApiKey k) {
        return tenants.findById(k.getTenantId())
                .orElseThrow(() -> new SecurityException("Tenant not found for API key"));
    }

    public List<Map<String, Object>> publicLeads(Tenant tenant, int limit) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Lead l : leads.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", l.getId()); m.put("name", l.getName()); m.put("phone", l.getPhone());
            m.put("status", l.getStatus() == null ? null : l.getStatus().name());
            m.put("interest", l.getInterestTreatment()); m.put("channel", l.getChannel());
            m.put("attribution", attributionOf(l));
            m.put("createdAt", l.getCreatedAt() == null ? null : l.getCreatedAt().toString());
            out.add(m);
            if (out.size() >= Math.max(1, Math.min(200, limit))) break;
        }
        return out;
    }

    @Transactional
    public Map<String, Object> publicCreateLead(Tenant tenant, Map<String, Object> body) {
        String name = trim(str(body, "name"));
        String phone = trim(str(body, "phone"));
        String email = trim(str(body, "email"));
        if (!notBlank(phone) && !notBlank(email)) {
            throw new IllegalArgumentException("phone or email is required");
        }
        boolean created = upsertLead(tenant, "api", name, phone, email, str(body, "interest"), body);
        if (created) {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("name", name); data.put("phone", phone); data.put("email", email);
            data.put("source", "public_api");
            data.putAll(attributionFrom(body));
            emitEvent(tenant, "lead.created", data);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("created", Boolean.valueOf(created));
        return out;
    }

    public List<Map<String, Object>> publicBookings(Tenant tenant, int limit) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (BookingRequest b : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", b.getId()); m.put("name", b.getName()); m.put("phone", b.getPhone());
            m.put("treatment", b.getTreatment()); m.put("status", b.getStatus());
            m.put("preferredDate", b.getPreferredDate()); m.put("preferredTime", b.getPreferredTime());
            m.put("slotStart", b.getSlotStart() == null ? null : b.getSlotStart().toString());
            m.put("createdAt", b.getCreatedAt() == null ? null : b.getCreatedAt().toString());
            out.add(m);
            if (out.size() >= Math.max(1, Math.min(200, limit))) break;
        }
        return out;
    }

    static Map<String, Object> attributionFrom(Map<String, Object> body) {
        Lead probe = new Lead();
        applyAttribution(probe, body);
        return attributionOf(probe);
    }

    /**
     * Public API booking request. Team-confirm-first: always SENT_TO_RECEPTIONIST,
     * never auto-confirmed, no slot promised. Duplicate open request returns as-is.
     */
    @Transactional
    public Map<String, Object> publicCreateBooking(Tenant tenant, Map<String, Object> body) {
        String name = trim(str(body, "name"));
        String phone = trim(str(body, "phone"));
        if (!notBlank(phone)) throw new IllegalArgumentException("phone is required");
        String treatment = trim(firstNonBlank(body, "treatment", "service", "interest"));
        String preferredDate = trim(firstNonBlank(body, "preferredDate", "preferred_date", "date"));
        String preferredTime = trim(firstNonBlank(body, "preferredTime", "preferred_time", "time"));
        for (BookingRequest b : bookings.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            boolean open = BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())
                    || BookingRequest.COLLECTING.equals(b.getStatus());
            if (open && phone.equals(trim(b.getPhone()))
                    && preferredDate.equals(trim(b.getPreferredDate()))
                    && preferredTime.equals(trim(b.getPreferredTime()))) {
                Map<String, Object> dup = new LinkedHashMap<String, Object>();
                dup.put("ok", Boolean.TRUE);
                dup.put("created", Boolean.FALSE);
                dup.put("bookingId", b.getId());
                dup.put("status", b.getStatus());
                dup.put("message", "Same open booking request already exists — not duplicated.");
                return dup;
            }
        }
        // Lead first (dedupe + attribution), then the booking request.
        upsertLead(tenant, "api", name, phone, trim(str(body, "email")), treatment, body);
        BookingRequest booking = new BookingRequest();
        booking.setTenantId(tenant.getId());
        booking.setWaUser(phone);
        booking.setName(name);
        booking.setPhone(phone);
        booking.setTreatment(treatment);
        booking.setPreferredDate(preferredDate);
        booking.setPreferredTime(preferredTime);
        booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        booking.setNotifiedVia("dashboard");
        booking.setSentAt(Instant.now());
        booking = bookings.save(booking);
        Map<String, Object> data = bookingData(booking, null);
        data.put("email", trim(str(body, "email")));
        data.put("source", "public_api");
        data.putAll(attributionFrom(body));
        emitEvent(tenant, "booking.created", data);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("created", Boolean.TRUE);
        out.put("bookingId", booking.getId());
        out.put("status", booking.getStatus());
        out.put("message", "Booking request received. The team will confirm — no slot is promised yet.");
        return out;
    }

    public Map<String, Object> apiDocs() {
        Map<String, Object> d = new LinkedHashMap<String, Object>();
        d.put("basePath", "/api/public/v1");
        d.put("auth", "Header X-Api-Key: ak_live_… (or Authorization: Bearer ak_live_…)");
        d.put("rateLimit", "Per key, per minute (set when the key is created). HTTP 429 when exceeded.");
        List<Map<String, Object>> endpoints = new ArrayList<Map<String, Object>>();
        endpoints.add(endpoint("GET", "/api/public/v1/leads?limit=50", "leads:read", "List recent leads"));
        endpoints.add(endpoint("POST", "/api/public/v1/leads", "leads:write",
                "Create a lead {name, phone, email, interest} — deduped by phone/email"));
        endpoints.add(endpoint("GET", "/api/public/v1/bookings?limit=50", "bookings:read", "List recent bookings"));
        endpoints.add(endpoint("POST", "/api/public/v1/bookings", "bookings:write",
                "Create a booking request {name, phone, treatment, preferredDate, preferredTime, utm_source, utm_campaign, ad_id} — team confirms, never auto-confirmed"));
        endpoints.add(endpoint("GET", "/api/public/v1/docs", null, "This document"));
        d.put("endpoints", endpoints);
        d.put("webhooks", "Outbound events are POSTed as {event, company, sentAt, data} with "
                + "X-Antcore-Signature: sha256=<HMAC-SHA256 hex of the raw body, using your signing secret>. "
                + "Inbound: POST /api/integrations/inbound/{connectionId} with the same signature "
                + "(or X-Antcore-Token: <signing secret>) and {name, phone, email, interest}.");
        d.put("events", EVENTS);
        d.put("scopes", SCOPES);
        d.put("recipes", recipes());
        d.put("conversions", "Meta Conversions API (Lead/Schedule/Purchase/Contact) and TikTok Events API "
                + "(SubmitForm/Schedule/CompletePayment/Contact) send server events from the same "
                + "lead/booking/payment/handover events when the owner connects a dataset/pixel + token "
                + "in Integrations. Phone/email are SHA-256 hashed; ad click ids (ctwa_clid/ttclid) are "
                + "captured first-touch on the lead. Nothing is sent until a real test succeeds.");
        d.put("retry", "Failed webhook/conversion deliveries retry automatically (1m, 5m, 30m, 2h, 12h; "
                + "max 5 attempts) with the same eventId. Receivers should dedupe by X-Antcore-Event-Id.");
        return d;
    }

    private Map<String, Object> endpoint(String method, String path, String scope, String desc) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("method", method); m.put("path", path); m.put("scope", scope); m.put("description", desc);
        return m;
    }

    // ------------------------------------------------------------------ logs / records views
    public List<Map<String, Object>> logViews(Long tenantId) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (IntegrationSyncLog l : logs.findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, 50))) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("id", l.getId());
            m.put("connectionId", l.getConnectionId());
            m.put("provider", l.getProvider());
            m.put("direction", l.getDirection());
            m.put("action", l.getAction());
            m.put("status", l.getStatus());
            m.put("message", l.getMessage());
            m.put("recordCount", l.getRecordCount());
            m.put("retryable", Boolean.valueOf(IntegrationSyncLog.FAILED.equals(l.getStatus())
                    && l.getConnectionId() != null));
            m.put("attemptCount", Integer.valueOf(l.getAttemptCount() == null ? 1 : l.getAttemptCount().intValue()));
            m.put("nextRetryAt", l.getNextRetryAt() == null ? null : l.getNextRetryAt().toString());
            m.put("eventId", l.getEventId());
            m.put("createdAt", l.getCreatedAt() == null ? null : l.getCreatedAt().toString());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> recordViews(Long tenantId) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (IntegrationRecord r : records.findByTenantIdOrderBySyncedAtDesc(tenantId, PageRequest.of(0, 30))) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("provider", r.getProvider());
            m.put("kind", r.getKind());
            m.put("externalId", r.getExternalId());
            m.put("title", r.getTitle());
            m.put("summary", parseMap(r.getSummaryJson()));
            m.put("syncedAt", r.getSyncedAt() == null ? null : r.getSyncedAt().toString());
            out.add(m);
        }
        return out;
    }

    public Map<String, Object> recordCounts(Long tenantId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        for (String p : Arrays.asList(IntegrationConnection.SHOPIFY, IntegrationConnection.WOOCOMMERCE, IntegrationConnection.HUBSPOT)) {
            for (String kind : Arrays.asList("order", "product", "customer", "contact", "deal")) {
                long n = records.countByTenantIdAndProviderAndKind(tenantId, p, kind);
                if (n > 0) out.put(p + ":" + kind, Long.valueOf(n));
            }
        }
        return out;
    }

    private void addLog(Long tenantId, IntegrationConnection c, String direction, String action,
                        String status, String message, int count, String payloadJson) {
        addLog(tenantId, c, direction, action, status, message, count, payloadJson, 1, null, null);
    }

    private void addLog(Long tenantId, IntegrationConnection c, String direction, String action,
                        String status, String message, int count, String payloadJson,
                        int attempt, Instant nextRetryAt, String eventId) {
        IntegrationSyncLog l = new IntegrationSyncLog();
        l.setTenantId(tenantId);
        l.setConnectionId(c == null ? null : c.getId());
        l.setProvider(c == null ? null : c.getProvider());
        l.setDirection(direction);
        l.setAction(action);
        l.setStatus(status);
        l.setMessage(message == null ? "" : (message.length() > 1000 ? message.substring(0, 1000) : message));
        l.setRecordCount(Integer.valueOf(count));
        l.setPayloadJson(payloadJson);
        l.setAttemptCount(Integer.valueOf(attempt));
        l.setNextRetryAt(nextRetryAt);
        l.setEventId(eventId);
        logs.save(l);
    }

    // ------------------------------------------------------------------ helpers
    private String secretValue(IntegrationConnection c, String field) {
        Object v = parseMap(decryptOrEmpty(c.getSecretEncrypted())).get(field);
        return v == null ? "" : String.valueOf(v);
    }

    private String decryptOrEmpty(String stored) {
        if (!notBlank(stored)) return "";
        try {
            return crypto.decrypt(stored);
        } catch (Exception e) {
            return "";
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> parseMap(String text) {
        if (!notBlank(text)) return new LinkedHashMap<String, Object>();
        try {
            Map<String, Object> m = json.readValue(text, new TypeReference<Map<String, Object>>() {});
            return m == null ? new LinkedHashMap<String, Object>() : m;
        } catch (Exception e) {
            return new LinkedHashMap<String, Object>();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<String, Object>();
    }

    public String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Could not build JSON payload");
        }
    }

    static boolean notBlank(String s) { return s != null && !s.trim().isEmpty(); }
    static String trim(String s) { return s == null ? "" : s.trim(); }

    static String str(Map<?, ?> m, String key) {
        if (m == null || m.get(key) == null) return "";
        return String.valueOf(m.get(key));
    }

    private String firstNonBlank(Map<?, ?> m, String... keys) {
        for (String k : keys) if (notBlank(str(m, k))) return str(m, k).trim();
        return "";
    }

    private List<Object> row(Object... cells) {
        List<Object> r = new ArrayList<Object>();
        for (Object c : cells) r.add(c == null ? "" : c);
        return r;
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders h = new HttpHeaders();
        h.set("Authorization", "Bearer " + token);
        return h;
    }

    private HttpHeaders jsonHeaders(String token) {
        HttpHeaders h = bearer(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private String hostOf(String url) {
        try { return new URI(url).getHost(); } catch (Exception e) { return "webhook"; }
    }

    public String friendlyError(Exception e) {
        if (e instanceof HttpStatusCodeException) {
            HttpStatusCodeException h = (HttpStatusCodeException) e;
            String body = h.getResponseBodyAsString();
            if (body != null && body.length() > 300) body = body.substring(0, 300);
            return "HTTP " + h.getRawStatusCode() + (notBlank(body) ? ": " + body : "");
        }
        String msg = e.getMessage();
        return notBlank(msg) ? msg : e.getClass().getSimpleName();
    }

    public String randomToken(int bytes) {
        byte[] b = new byte[bytes];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String sha256Hex(String value) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage());
        }
    }

    public static String hmacHex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] d = mac.doFinal((body == null ? "" : body).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage());
        }
    }

    private static String b64url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
