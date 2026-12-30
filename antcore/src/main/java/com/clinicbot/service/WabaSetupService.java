package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.ChannelProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Customer WhatsApp Business Account (WABA) setup, tenant-isolated:
 * Embedded Signup (code exchange) or manual WABA id + phone number id +
 * access token (AES-256-GCM encrypted, never returned). Templates sync,
 * webhook subscription and test send all use THIS tenant's token first.
 */
@Service
public class WabaSetupService {

    private static final Logger log = LoggerFactory.getLogger(WabaSetupService.class);

    private final TenantRepository tenants;
    private final WaTemplateRepository templateRepo;
    private final MetaWhatsAppService meta;
    private final CampaignService campaigns;
    private final ModelKeyCrypto crypto;
    private final ChannelProperties channels;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper json = new ObjectMapper();

    public WabaSetupService(TenantRepository tenants,
                            WaTemplateRepository templateRepo,
                            MetaWhatsAppService meta,
                            CampaignService campaigns,
                            ModelKeyCrypto crypto,
                            ChannelProperties channels,
                            MetaProperties metaProperties,
                            AppProperties appProperties,
                            RestTemplate restTemplate) {
        this.tenants = tenants;
        this.templateRepo = templateRepo;
        this.meta = meta;
        this.campaigns = campaigns;
        this.crypto = crypto;
        this.channels = channels;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.restTemplate = restTemplate;
    }

    public Map<String, Object> status(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean ownToken = notBlank(tenant.getMetaAccessTokenEnc());
        out.put("tenantName", tenant.getName());
        out.put("wabaId", tenant.getMetaWabaId());
        out.put("phoneNumberId", tenant.getMetaPhoneNumberId());
        out.put("displayPhone", tenant.getMetaDisplayPhone());
        out.put("verifiedName", tenant.getMetaVerifiedName());
        out.put("source", tenant.getMetaWabaSource());
        out.put("tokenSet", Boolean.valueOf(ownToken));
        out.put("usingPlatformToken", Boolean.valueOf(!ownToken && meta.tokenConfigured()));
        out.put("connected", Boolean.valueOf(notBlank(tenant.getMetaWabaId())
                && notBlank(tenant.getMetaPhoneNumberId()) && meta.tokenConfiguredFor(tenant)));
        out.put("webhookSubscribedAt", text(tenant.getMetaWebhookSubscribedAt()));
        out.put("webhookUrl", baseUrl() + "/webhooks/meta");
        out.put("templatesSyncedAt", text(tenant.getMetaTemplatesSyncedAt()));
        out.put("templatesCount", tenant.getMetaTemplatesCount());
        out.put("testSentAt", text(tenant.getMetaTestSentAt()));
        out.put("lastError", tenant.getMetaLastError());
        out.put("mockMeta", Boolean.valueOf(meta.mockEnabled()));
        Map<String, Object> embedded = new LinkedHashMap<String, Object>();
        embedded.put("appId", channels.getFacebookAppId());
        embedded.put("configId", channels.getWhatsappEmbeddedSignupConfigId());
        embedded.put("ready", Boolean.valueOf(notBlank(channels.getFacebookAppId())
                && notBlank(channels.getWhatsappEmbeddedSignupConfigId())
                && notBlank(channels.getFacebookAppSecret())));
        // Env names are superuser-only setup detail; the controller strips
        // this list for company admins so customers never see server config.
        List<String> missing = new ArrayList<String>();
        if (!notBlank(channels.getFacebookAppId())) missing.add("META_APP_ID");
        if (!notBlank(channels.getFacebookAppSecret())) missing.add("META_APP_SECRET");
        if (!notBlank(channels.getWhatsappEmbeddedSignupConfigId())) {
            missing.add("META_WHATSAPP_EMBEDDED_SIGNUP_CONFIG_ID");
        }
        embedded.put("missing", missing);
        out.put("embeddedSignup", embedded);
        List<Map<String, Object>> templates = new ArrayList<Map<String, Object>>();
        for (WaTemplate template : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("name", template.getName());
            row.put("language", template.getLanguage());
            row.put("category", template.getCategory());
            row.put("status", template.getStatus());
            row.put("syncedAt", text(template.getSyncedAt()));
            templates.add(row);
        }
        out.put("templates", templates);
        return out;
    }

    /** Manual setup: ids + token validated, token encrypted, phone id unique per tenant. */
    @Transactional
    public Map<String, Object> saveManual(Tenant tenant, Map<String, Object> body) {
        String wabaId = str(body == null ? null : body.get("wabaId"));
        String phoneNumberId = str(body == null ? null : body.get("phoneNumberId"));
        String accessToken = str(body == null ? null : body.get("accessToken"));
        if (!notBlank(wabaId) || !wabaId.trim().matches("[0-9]{5,32}")) {
            throw new IllegalArgumentException("Enter the WhatsApp Business Account ID (numbers only, from Meta WhatsApp Manager).");
        }
        if (!notBlank(phoneNumberId) || !phoneNumberId.trim().matches("[0-9]{5,32}")) {
            throw new IllegalArgumentException("Enter the Phone number ID (numbers only, from Meta WhatsApp API Setup).");
        }
        Tenant other = tenants.findByMetaPhoneNumberId(phoneNumberId.trim()).orElse(null);
        if (other != null && !other.getId().equals(tenant.getId())) {
            throw new IllegalArgumentException("That phone number ID belongs to another company.");
        }
        tenant.setMetaWabaId(wabaId.trim());
        tenant.setMetaPhoneNumberId(phoneNumberId.trim());
        tenant.setMetaWabaSource("manual");
        if (notBlank(accessToken)) {
            tenant.setMetaAccessTokenEnc(crypto.encrypt(accessToken.trim()));
        } else if (!notBlank(tenant.getMetaAccessTokenEnc()) && !meta.tokenConfigured()) {
            throw new IllegalArgumentException(
                    "Paste this company's WhatsApp access token. It is encrypted on the server and never shown again.");
        }
        if (body != null && body.containsKey("displayPhone")) {
            tenant.setMetaDisplayPhone(emptyToNull(str(body.get("displayPhone"))));
        }
        tenant.setMetaLastError(null);
        tenants.save(tenant);
        refreshPhoneProfile(tenant);
        return status(tenant);
    }

    /**
     * Embedded Signup finish: exchange the JS SDK code for a business token,
     * store ids + encrypted token, subscribe this app to the WABA webhook.
     */
    @Transactional
    public Map<String, Object> finishEmbeddedSignup(Tenant tenant, Map<String, Object> body) {
        String code = str(body == null ? null : body.get("code"));
        String wabaId = str(body == null ? null : body.get("wabaId"));
        String phoneNumberId = str(body == null ? null : body.get("phoneNumberId"));
        if (!notBlank(code)) {
            throw new IllegalArgumentException("Embedded Signup did not return a code. Try again.");
        }
        if (!notBlank(channels.getFacebookAppId()) || !notBlank(channels.getFacebookAppSecret())) {
            throw new IllegalStateException(
                    "One-click WhatsApp connection is not available yet. Please contact support.");
        }
        String token;
        try {
            String url = metaProperties.getWhatsapp().getApiBase() + "/oauth/access_token"
                    + "?client_id=" + enc(channels.getFacebookAppId())
                    + "&client_secret=" + enc(channels.getFacebookAppSecret())
                    + "&code=" + enc(code.trim());
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<String>(new HttpHeaders()), String.class);
            token = json.readTree(response.getBody()).path("access_token").asText("");
        } catch (RestClientResponseException ex) {
            throw new IllegalStateException("Meta rejected the Embedded Signup code: " + graphError(ex));
        } catch (Exception ex) {
            throw new IllegalStateException("Embedded Signup code exchange failed. Try again or use manual setup.");
        }
        if (!notBlank(token)) {
            throw new IllegalStateException("Meta did not return an access token for this signup.");
        }
        // Session info can be missing (popup closed early / older SDK): discover
        // the WABA from the token's granular scopes, then its phone numbers.
        if (!notBlank(wabaId)) {
            wabaId = discoverWabaId(token);
        }
        if (!notBlank(phoneNumberId) && notBlank(wabaId)) {
            phoneNumberId = discoverPhoneNumberId(token, wabaId.trim());
        }
        if (notBlank(phoneNumberId)) {
            Tenant other = tenants.findByMetaPhoneNumberId(phoneNumberId.trim()).orElse(null);
            if (other != null && !other.getId().equals(tenant.getId())) {
                throw new IllegalArgumentException("That phone number ID belongs to another company.");
            }
            tenant.setMetaPhoneNumberId(phoneNumberId.trim());
        }
        if (notBlank(wabaId)) {
            tenant.setMetaWabaId(wabaId.trim());
        }
        tenant.setMetaAccessTokenEnc(crypto.encrypt(token.trim()));
        tenant.setMetaWabaSource("embedded_signup");
        tenant.setMetaLastError(null);
        tenants.save(tenant);
        // Best-effort: webhook subscription + phone profile; status shows the result.
        try {
            subscribeWebhook(tenant);
        } catch (RuntimeException ex) {
            tenant.setMetaLastError(clip(ex.getMessage()));
            tenants.save(tenant);
        }
        registerPhoneIfNeeded(tenant);
        refreshPhoneProfile(tenant);
        // Best-effort template sync so Campaigns works immediately after connect.
        try {
            int count = campaigns.syncTemplates(tenant);
            tenant.setMetaTemplatesSyncedAt(Instant.now());
            tenant.setMetaTemplatesCount(Integer.valueOf(count));
            tenants.save(tenant);
        } catch (RuntimeException ex) {
            log.warn("Template sync after Embedded Signup failed tenant={}: {}",
                    tenant.getCode(), ex.getMessage());
        }
        return status(tenant);
    }

    /** WABA id from debug_token granular scopes (whatsapp_business_management target). */
    private String discoverWabaId(String token) {
        try {
            String url = metaProperties.getWhatsapp().getApiBase() + "/debug_token"
                    + "?input_token=" + enc(token)
                    + "&access_token=" + enc(channels.getFacebookAppId() + "|" + channels.getFacebookAppSecret());
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<String>(new HttpHeaders()), String.class);
            JsonNode scopes = json.readTree(response.getBody()).path("data").path("granular_scopes");
            for (JsonNode scope : scopes) {
                String name = scope.path("scope").asText("");
                if (name.startsWith("whatsapp_business")) {
                    for (JsonNode target : scope.path("target_ids")) {
                        String id = target.asText("");
                        if (notBlank(id)) return id;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Embedded Signup WABA discovery failed: {}", ex.getMessage());
        }
        return null;
    }

    /** First phone number on the WABA, preferring one already CONNECTED. */
    private String discoverPhoneNumberId(String token, String wabaId) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            String url = metaProperties.getWhatsapp().getApiBase() + "/" + wabaId
                    + "/phone_numbers?fields=id,display_phone_number,verified_name,status";
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
            String first = null;
            for (JsonNode row : json.readTree(response.getBody()).path("data")) {
                String id = row.path("id").asText("");
                if (!notBlank(id)) continue;
                if (first == null) first = id;
                if ("CONNECTED".equalsIgnoreCase(row.path("status").asText(""))) return id;
            }
            return first;
        } catch (Exception ex) {
            log.warn("Embedded Signup phone discovery failed: {}", ex.getMessage());
            return null;
        }
    }

    /**
     * Register the number for Cloud API when it is not CONNECTED yet.
     * Generates a per-number PIN, stores it encrypted (needed to re-register),
     * and never returns it. Best-effort: failure is recorded, not fatal.
     */
    private void registerPhoneIfNeeded(Tenant tenant) {
        if (!notBlank(tenant.getMetaPhoneNumberId()) || meta.mockEnabled()) return;
        String token = meta.tokenFor(tenant);
        if (!notBlank(token)) return;
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            String base = metaProperties.getWhatsapp().getApiBase() + "/"
                    + tenant.getMetaPhoneNumberId().trim();
            ResponseEntity<String> response = restTemplate.exchange(
                    base + "?fields=status,code_verification_status",
                    HttpMethod.GET, new HttpEntity<String>(headers), String.class);
            String status = json.readTree(response.getBody()).path("status").asText("");
            if ("CONNECTED".equalsIgnoreCase(status)) return;
            String pin = null;
            if (notBlank(tenant.getMetaRegisterPinEnc())) {
                try { pin = crypto.decrypt(tenant.getMetaRegisterPinEnc()); } catch (Exception ignored) { }
            }
            if (!notBlank(pin)) {
                pin = String.format("%06d", Integer.valueOf(
                        new java.security.SecureRandom().nextInt(1000000)));
                tenant.setMetaRegisterPinEnc(crypto.encrypt(pin));
                tenants.save(tenant);
            }
            headers.setContentType(MediaType.APPLICATION_JSON);
            String body = "{\"messaging_product\":\"whatsapp\",\"pin\":\"" + pin + "\"}";
            restTemplate.exchange(base + "/register", HttpMethod.POST,
                    new HttpEntity<String>(body, headers), String.class);
        } catch (RestClientResponseException ex) {
            tenant.setMetaLastError(clip("Phone registration: " + graphError(ex)));
            tenants.save(tenant);
        } catch (Exception ex) {
            log.warn("Phone registration failed tenant={}: {}", tenant.getCode(), ex.getMessage());
        }
    }

    /** POST /{waba}/subscribed_apps with this tenant's token. */
    @Transactional
    public Map<String, Object> subscribeWebhook(Tenant tenant) {
        requireWaba(tenant);
        String token = meta.tokenFor(tenant);
        if (!notBlank(token)) {
            throw new IllegalStateException("WhatsApp access token is not set for this company.");
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            headers.setContentType(MediaType.APPLICATION_JSON);
            String url = metaProperties.getWhatsapp().getApiBase() + "/"
                    + tenant.getMetaWabaId().trim() + "/subscribed_apps";
            restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>("{}", headers), String.class);
        } catch (RestClientResponseException ex) {
            String message = "Webhook subscribe failed: " + graphError(ex);
            tenant.setMetaLastError(clip(message));
            tenants.save(tenant);
            throw new IllegalStateException(message);
        }
        tenant.setMetaWebhookSubscribedAt(Instant.now());
        tenant.setMetaLastError(null);
        tenants.save(tenant);
        return status(tenant);
    }

    @Transactional
    public Map<String, Object> syncTemplates(Tenant tenant) {
        requireWaba(tenant);
        try {
            int count = campaigns.syncTemplates(tenant);
            tenant.setMetaTemplatesSyncedAt(Instant.now());
            tenant.setMetaTemplatesCount(Integer.valueOf(count));
            tenant.setMetaLastError(null);
            tenants.save(tenant);
        } catch (RuntimeException ex) {
            tenant.setMetaLastError(clip(ex.getMessage()));
            tenants.save(tenant);
            throw ex;
        }
        return status(tenant);
    }

    /** Test send: template when named, else free-form text (24h window only). */
    @Transactional
    public Map<String, Object> testSend(Tenant tenant, Map<String, Object> body) {
        if (!notBlank(tenant.getMetaPhoneNumberId())) {
            throw new IllegalStateException("Save the Phone number ID first, then send a test.");
        }
        String to = str(body == null ? null : body.get("to"));
        if (!notBlank(to)) {
            throw new IllegalArgumentException("Enter the test recipient number with country code, e.g. 60123456789.");
        }
        String templateName = str(body == null ? null : body.get("templateName"));
        String language = str(body == null ? null : body.get("language"));
        try {
            String wamid;
            if (notBlank(templateName)) {
                wamid = meta.sendTemplate(tenant.getMetaPhoneNumberId(), to.trim(),
                        templateName.trim(), notBlank(language) ? language.trim() : "en",
                        new ArrayList<String>());
            } else {
                String text = str(body == null ? null : body.get("text"));
                wamid = meta.sendText(tenant.getMetaPhoneNumberId(), to.trim(),
                        notBlank(text) ? text.trim()
                                : "Hi from " + tenant.getName() + " via AntcoreAI. WhatsApp test message.");
            }
            tenant.setMetaTestSentAt(Instant.now());
            tenant.setMetaLastError(null);
            tenants.save(tenant);
            Map<String, Object> out = status(tenant);
            out.put("wamid", wamid);
            out.put("mock", Boolean.valueOf(meta.mockEnabled()));
            return out;
        } catch (RuntimeException ex) {
            tenant.setMetaLastError(clip(ex.getMessage()));
            tenants.save(tenant);
            throw ex;
        }
    }

    /** Display phone + verified name from Graph; best-effort, never fails setup. */
    private void refreshPhoneProfile(Tenant tenant) {
        if (!notBlank(tenant.getMetaPhoneNumberId())) {
            return;
        }
        String token = meta.tokenFor(tenant);
        if (!notBlank(token) || meta.mockEnabled()) {
            return;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            String url = metaProperties.getWhatsapp().getApiBase() + "/"
                    + tenant.getMetaPhoneNumberId().trim()
                    + "?fields=display_phone_number,verified_name";
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
            JsonNode node = json.readTree(response.getBody());
            String display = node.path("display_phone_number").asText("");
            String verified = node.path("verified_name").asText("");
            if (notBlank(display)) tenant.setMetaDisplayPhone(display);
            if (notBlank(verified)) tenant.setMetaVerifiedName(verified);
            tenants.save(tenant);
        } catch (Exception ex) {
            log.warn("WhatsApp phone profile refresh failed tenant={}: {}",
                    tenant.getCode(), ex.getMessage());
        }
    }

    private void requireWaba(Tenant tenant) {
        if (!notBlank(tenant.getMetaWabaId())) {
            throw new IllegalStateException("Save the WhatsApp Business Account ID first.");
        }
    }

    private String baseUrl() {
        String base = appProperties.getPublicBaseUrl();
        if (!notBlank(base)) base = "https://antcore.ai";
        return base.trim().replaceAll("/+$", "");
    }

    private String graphError(RestClientResponseException ex) {
        try {
            JsonNode error = json.readTree(ex.getResponseBodyAsString()).path("error");
            String message = error.path("message").asText("");
            int code = error.path("code").asInt(0);
            if (notBlank(message)) {
                return (code > 0 ? "(#" + code + ") " : "") + message;
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "HTTP " + ex.getRawStatusCode();
    }

    private static String enc(String value) {
        try {
            return java.net.URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Exception ex) {
            return value == null ? "" : value;
        }
    }

    private static String clip(String value) {
        if (value == null) return null;
        return value.length() > 500 ? value.substring(0, 500) : value;
    }

    private static String emptyToNull(String value) {
        return notBlank(value) ? value.trim() : null;
    }

    private static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    private static String text(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
