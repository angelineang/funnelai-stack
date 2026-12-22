package com.clinicbot.service;

import com.clinicbot.config.IntegrationProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.IntegrationConnection;
import com.clinicbot.domain.IntegrationRecord;
import com.clinicbot.domain.IntegrationSyncLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.PublicApiKey;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.IntegrationConnectionRepository;
import com.clinicbot.repository.IntegrationRecordRepository;
import com.clinicbot.repository.IntegrationSyncLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PublicApiKeyRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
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
            IntegrationConnection.ZAPIER, IntegrationConnection.WEBHOOK);
    public static final List<String> EVENTS = Arrays.asList(
            "lead.created", "booking.created", "booking.confirmed", "test.ping");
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
        out.put("env", env);
        return out;
    }

    public List<Map<String, Object>> providerMeta() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        out.add(meta(IntegrationConnection.GOOGLE_SHEETS, "Google Sheets",
                Arrays.asList("spreadsheetId", "leadsSheet", "bookingsSheet"),
                Arrays.asList("serviceAccountJson", "accessToken"),
                Arrays.asList("export_leads", "export_bookings", "import_leads")));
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
        out.add(meta(IntegrationConnection.WEBHOOK, "Webhooks",
                Arrays.asList("webhookUrl", "events"), Collections.<String>emptyList(),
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
        } else if (IntegrationConnection.ZAPIER.equals(p) || IntegrationConnection.WEBHOOK.equals(p)) {
            if (!notBlank(str(cfg, "webhookUrl"))) missing.add("webhookUrl");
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
        boolean isWebhook = IntegrationConnection.ZAPIER.equals(c.getProvider())
                || IntegrationConnection.WEBHOOK.equals(c.getProvider());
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
        if ((IntegrationConnection.ZAPIER.equals(provider) || IntegrationConnection.WEBHOOK.equals(provider))
                && notBlank(str(cfg, "webhookUrl"))) {
            cfg.put("webhookUrl", requirePublicHttps(str(cfg, "webhookUrl"), "Webhook URL"));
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
        if (log.getConnectionId() == null) throw new IllegalArgumentException("This log has no connection to retry");
        IntegrationConnection c = require(tenant, log.getConnectionId());
        if (log.getAction() != null && log.getAction().startsWith("event:")) {
            Map<String, Object> payload = parseMap(log.getPayloadJson());
            String event = log.getAction().substring("event:".length());
            return deliverEvent(tenant, c, event, payload);
        }
        return runAction(tenant, c, log.getAction() == null ? "test" : log.getAction(), log.getPayloadJson());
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
        } else if (IntegrationConnection.ZAPIER.equals(p) || IntegrationConnection.WEBHOOK.equals(p)) {
            if ("test".equals(action) || "send_test".equals(action)) {
                Map<String, Object> payload = eventPayload(tenant, "test.ping",
                        Collections.<String, Object>singletonMap("message", "AntcoreAI test ping"));
                Map<String, Object> r = deliverEvent(tenant, c, "test.ping", payload);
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
            rows.add(row("id", "name", "phone", "status", "interest", "channel", "preferred_day", "preferred_time", "created_at"));
            for (Lead l : leads.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
                rows.add(row(l.getId(), l.getName(), l.getPhone(), l.getStatus() == null ? "" : l.getStatus().name(),
                        l.getInterestTreatment(), l.getChannel(), l.getPreferredDay(), l.getPreferredTime(),
                        l.getCreatedAt() == null ? "" : l.getCreatedAt().toString()));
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
            if (upsertLead(tenant, "google_sheets", name, phone, email,
                    cell(r, col, "interest"))) created++;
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

    /** Create a CRM lead if this phone/email is new for the tenant. Returns true when created. */
    public boolean upsertLead(Tenant tenant, String source, String name, String phone,
                              String email, String interest) {
        String key = notBlank(phone) ? phone.replaceAll("[^0-9+]", "") : trim(email).toLowerCase();
        if (!notBlank(key)) return false;
        String waUser = "int:" + source + ":" + key;
        if (waUser.length() > 64) waUser = waUser.substring(0, 64);
        if (leads.findByTenantIdAndWaUser(tenant.getId(), waUser).isPresent()) return false;
        Lead lead = new Lead();
        lead.setTenantId(tenant.getId());
        lead.setWaUser(waUser);
        lead.setName(trim(name));
        lead.setPhone(trim(phone));
        lead.setStatus(LeadStatus.NEW);
        lead.setInterestTreatment(trim(interest));
        lead.setChannel(source.length() > 16 ? source.substring(0, 16) : source);
        lead.setReferralSource(source);
        lead.setLastMessageAt(Instant.now());
        leads.save(lead);
        return true;
    }

    // ------------------------------------------------------------------ outbound webhooks / Zapier
    public Map<String, Object> eventPayload(Tenant tenant, String event, Map<String, Object> data) {
        Map<String, Object> p = new LinkedHashMap<String, Object>();
        p.put("event", event);
        p.put("company", tenant.getCode());
        p.put("sentAt", Instant.now().toString());
        p.put("data", data == null ? Collections.emptyMap() : data);
        return p;
    }

    /** Fan an event out to every enabled Zapier/webhook connection subscribed to it. */
    @Transactional
    public int emitEvent(Tenant tenant, String event, Map<String, Object> data) {
        int delivered = 0;
        List<IntegrationConnection> targets = connections.findByTenantIdAndProviderInAndEnabledTrue(
                tenant.getId(), Arrays.asList(IntegrationConnection.ZAPIER, IntegrationConnection.WEBHOOK));
        for (IntegrationConnection c : targets) {
            String events = str(parseMap(c.getConfigJson()), "events");
            if (notBlank(events) && !"*".equals(events.trim())
                    && !Arrays.asList(events.split("\\s*,\\s*")).contains(event)) continue;
            if (!notBlank(str(parseMap(c.getConfigJson()), "webhookUrl"))) continue;
            Map<String, Object> r = deliverEvent(tenant, c, event, eventPayload(tenant, event, data));
            if (Boolean.TRUE.equals(r.get("ok"))) delivered++;
        }
        return delivered;
    }

    /** Signed POST: X-Antcore-Signature: sha256=<hmac hex of raw body>. */
    @Transactional
    public Map<String, Object> deliverEvent(Tenant tenant, IntegrationConnection c,
                                            String event, Map<String, Object> payload) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String url = str(parseMap(c.getConfigJson()), "webhookUrl");
        String body = writeJson(payload);
        try {
            if (!notBlank(url)) throw new IllegalStateException("Webhook URL is not configured");
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.APPLICATION_JSON);
            h.set("X-Antcore-Event", event);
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
                    "Delivered to " + hostOf(url) + " (HTTP " + resp.getStatusCodeValue() + ")", 1, body);
            out.put("ok", Boolean.TRUE);
            out.put("message", "Delivered (HTTP " + resp.getStatusCodeValue() + ")");
        } catch (Exception e) {
            String msg = friendlyError(e);
            c.setStatus(IntegrationConnection.ERROR);
            c.setLastError(msg);
            c.setUpdatedAt(Instant.now());
            connections.save(c);
            addLog(tenant.getId(), c, "outbound", "event:" + event, IntegrationSyncLog.FAILED, msg, 0, body);
            out.put("ok", Boolean.FALSE);
            out.put("message", msg);
        }
        out.put("connection", connectionView(c));
        return out;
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
                firstNonBlank(data, "interest", "treatment", "message"));
        addLog(tenant.getId(), c, "inbound", "event:inbound", IntegrationSyncLog.SUCCESS,
                created ? "Lead created from inbound webhook" : "Inbound received (lead already existed)",
                created ? 1 : 0, null);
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
        boolean created = upsertLead(tenant, "api", name, phone, email, str(body, "interest"));
        if (created) {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("name", name); data.put("phone", phone); data.put("email", email);
            data.put("source", "public_api");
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
        endpoints.add(endpoint("GET", "/api/public/v1/docs", null, "This document"));
        d.put("endpoints", endpoints);
        d.put("webhooks", "Outbound events are POSTed as {event, company, sentAt, data} with "
                + "X-Antcore-Signature: sha256=<HMAC-SHA256 hex of the raw body, using your signing secret>. "
                + "Inbound: POST /api/integrations/inbound/{connectionId} with the same signature "
                + "(or X-Antcore-Token: <signing secret>) and {name, phone, email, interest}.");
        d.put("events", EVENTS);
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
