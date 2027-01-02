package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.util.PhoneNumbers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

@Service
public class MetaWhatsAppService {

    private static final Logger log = LoggerFactory.getLogger(MetaWhatsAppService.class);
    /** WhatsApp audio cap. The file is transcribed and not stored. */
    static final int MAX_AUDIO_BYTES = 16 * 1024 * 1024;

    private final RestTemplate restTemplate;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final TelemetryService telemetryService;
    private ModelKeyCrypto crypto;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCrypto(ModelKeyCrypto crypto) {
        this.crypto = crypto;
    }

    /** Tenant's own encrypted WhatsApp token first; platform token only as fallback. */
    public String tokenFor(Tenant tenant) {
        if (tenant != null && crypto != null
                && tenant.getMetaAccessTokenEnc() != null
                && !tenant.getMetaAccessTokenEnc().trim().isEmpty()) {
            try {
                String decrypted = crypto.decrypt(tenant.getMetaAccessTokenEnc());
                if (decrypted != null && !decrypted.trim().isEmpty()) {
                    return decrypted.trim();
                }
            } catch (RuntimeException ex) {
                log.warn("tenant WhatsApp token decrypt failed tenant={}", tenant.getCode());
            }
        }
        String platform = metaProperties.getWhatsapp().getAccessToken();
        return platform == null ? null : platform.trim();
    }

    public boolean tokenConfiguredFor(Tenant tenant) {
        String token = tokenFor(tenant);
        return token != null && !token.isEmpty() && !"changeme".equalsIgnoreCase(token);
    }
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MetaWhatsAppService(RestTemplate restTemplate,
                               MetaProperties metaProperties,
                               AppProperties appProperties,
                               TenantRepository tenantRepository,
                               TelemetryService telemetryService) {
        this.restTemplate = restTemplate;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.tenantRepository = tenantRepository;
        this.telemetryService = telemetryService;
    }

    /**
     * Send a free-form text (only deliverable inside the 24h customer-service
     * window). Returns Meta's wamid so delivery webhooks can update the
     * portal bubble, or "mock" when APP_MOCK_META is on (nothing was sent).
     * The recipient is canonicalised to digits-with-country-code first:
     * Meta rejects +60… / 012… forms some bookings are stored in.
     */
    public String sendText(String phoneNumberId, String rawToWaUser, String text) {
        String toWaUser = canonicalRecipient(rawToWaUser);
        Tenant tenant = resolveTenant(phoneNumberId);
        Long tenantId = tenant == null ? null : tenant.getId();
        String tenantCode = tenant == null ? null : tenant.getCode();
        String detail = "{\"to\":\"" + safe(toWaUser) + "\",\"preview\":\""
                + safe(TelemetryService.preview(text, 160)) + "\"}";
        if (appProperties.getMockMeta().isEnabled()) {
            log.warn("[MOCK META] outbound skipped — APP_MOCK_META=true. to={} phoneNumberId={}",
                    toWaUser, phoneNumberId);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    "mock:" + phoneNumberId, detail + ",\"mock\":true", tenantId, tenantCode, 200);
            return "mock";
        }
        String token = tokenFor(tenant);
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            log.error("WhatsApp outbound blocked: META_ACCESS_TOKEN missing on server (phoneNumberId={})",
                    phoneNumberId);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"META_ACCESS_TOKEN missing\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("META_ACCESS_TOKEN is not set on the server");
        }
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    "", "{\"error\":\"phone_number_id missing\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("WhatsApp phone_number_id is missing");
        }
        try {
            String url = metaProperties.getWhatsapp().getApiBase()
                    + "/" + phoneNumberId.trim() + "/messages";

            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            putRecipient(body, toWaUser);
            body.put("type", "text");
            ObjectNode textNode = body.putObject("text");
            textNode.put("body", text);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token.trim());

            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class);
            String wamid = "";
            try {
                JsonNode messages = objectMapper.readTree(response.getBody()).path("messages");
                wamid = messages.isArray() && messages.size() > 0
                        ? messages.get(0).path("id").asText("") : "";
            } catch (Exception ignored) {
                // A 200 without a parseable wamid still counts as accepted by Meta.
            }
            log.info("WhatsApp outbound ok phoneNumberId={} to={} wamid={}", phoneNumberId, toWaUser, wamid);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId.trim(), detail, tenantId, tenantCode, 200);
            return wamid;
        } catch (RestClientResponseException e) {
            String err = graphError(e.getResponseBodyAsString());
            log.error("WhatsApp Graph send failed phoneNumberId={} to={} http={} detail={}",
                    phoneNumberId, toWaUser, e.getRawStatusCode(), err);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"" + safe(err) + "\"}", tenantId, tenantCode, e.getRawStatusCode());
            throw new IllegalStateException("WhatsApp send failed: " + friendlySendError(err, toWaUser), e);
        } catch (Exception e) {
            log.error("Failed to send WhatsApp message phoneNumberId={} to={}", phoneNumberId, toWaUser, e);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"" + safe(e.getMessage()) + "\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("WhatsApp send failed", e);
        }
    }


    /** Upload + send a voice/audio note. Returns wamid or "mock". */
    public String sendAudio(String phoneNumberId, String rawToWaUser, byte[] bytes, String mime) {
        if (appProperties.getMockMeta().isEnabled()) return "mock";
        Tenant tenant = resolveTenant(phoneNumberId);
        requireTokenAndPhone(phoneNumberId, tenant);
        String token = tokenFor(tenant);
        String type = mime == null || mime.trim().isEmpty() ? "audio/ogg" : mime.trim();
        String filename = type.contains("mpeg") || type.contains("mp3") ? "voice.mp3"
                : type.contains("mp4") || type.contains("m4a") ? "voice.m4a"
                : type.contains("webm") ? "voice.webm" : "voice.ogg";
        try {
            ByteArrayResource file = new ByteArrayResource(bytes) {
                @Override public String getFilename() { return filename; }
            };
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<String, Object>();
            form.add("messaging_product", "whatsapp");
            form.add("type", type);
            form.add("file", file);
            HttpHeaders uploadHeaders = new HttpHeaders();
            uploadHeaders.setContentType(MediaType.MULTIPART_FORM_DATA);
            uploadHeaders.setBearerAuth(token.trim());
            String uploadUrl = metaProperties.getWhatsapp().getApiBase() + "/" + phoneNumberId.trim() + "/media";
            ResponseEntity<String> uploaded = restTemplate.exchange(uploadUrl, HttpMethod.POST,
                    new HttpEntity<MultiValueMap<String, Object>>(form, uploadHeaders), String.class);
            String mediaId = objectMapper.readTree(uploaded.getBody()).path("id").asText("");
            if (mediaId.isEmpty()) throw new IllegalStateException("WhatsApp voice upload failed");
            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            putRecipient(body, canonicalRecipient(rawToWaUser));
            body.put("type", "audio");
            ObjectNode audio = body.putObject("audio");
            audio.put("id", mediaId);
            if (type.contains("ogg")) audio.put("voice", true);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token.trim());
            String url = metaProperties.getWhatsapp().getApiBase() + "/" + phoneNumberId.trim() + "/messages";
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class);
            JsonNode messages = objectMapper.readTree(response.getBody()).path("messages");
            return messages.isArray() && messages.size() > 0 ? messages.get(0).path("id").asText("") : "";
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("WhatsApp voice send failed: " + graphError(e.getResponseBodyAsString()), e);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("WhatsApp voice send failed", e);
        }
    }

    /**
     * Phone numbers go in {@code to}; a BSUID (username customer, no number
     * shared) must go in {@code recipient} with {@code to} omitted.
     */
    static void putRecipient(ObjectNode body, String toWaUser) {
        if (com.clinicbot.util.WhatsAppIdentity.isBsuid(toWaUser)) {
            body.put("recipient", toWaUser.trim());
        } else {
            body.put("to", toWaUser);
        }
    }

    /**
     * #131030 is Meta's test-number fence, not a payload bug: the free
     * +1 555 test sender may only message phone numbers added + verified in
     * WhatsApp API Setup. A username (BSUID) customer has no number in the
     * webhook, so they cannot be allowlisted by username — their actual
     * phone number must be added/verified there, or a production business
     * number used (production numbers have no allowed list).
     */
    static String friendlySendError(String err, String toWaUser) {
        if (err == null) return err;
        String lower = err.toLowerCase();
        if ((err.contains("(#100)") && (lower.contains("authorization")
                || lower.contains("permission") || lower.contains("access token")))
                || err.contains("(#190)") || err.contains("(#200)")) {
            return "WhatsApp could not send this message because the WhatsApp connection "
                    + "needs reconnecting or permission approval. Reconnect WhatsApp in "
                    + "Dashboard, then Retry send. The customer did not receive this message.";
        }
        if (!err.contains("131030")) return err;
        boolean bsuid = com.clinicbot.util.WhatsAppIdentity.isBsuid(toWaUser);
        return "(#131030) Meta test-number restriction: this WhatsApp sender is Meta's "
                + "test number, which can only message recipients added and verified in "
                + "Meta WhatsApp API Setup. "
                + (bsuid
                        ? "This customer uses a WhatsApp username, so no phone number was shared "
                                + "and a username cannot be added to that list. Add the customer's "
                                + "actual phone number in API Setup and verify it, or switch to a "
                                + "production business number, then Retry send."
                        : "Add this recipient's phone number in API Setup and verify it, or switch "
                                + "to a production business number, then Retry send.");
    }

    /**
     * Owner-facing delivery error: raw Meta codes stay in logs, never on the
     * portal bubble. Also cleans legacy rows stored before friendly wording.
     */
    public static String ownerDeliveryError(String err) {
        if (err == null || err.trim().isEmpty()) {
            return err;
        }
        String friendly = friendlySendError(err, null);
        if (!err.equals(friendly)) {
            return friendly;
        }
        if (err.startsWith("WhatsApp send failed: ")
                || err.startsWith("WhatsApp template send failed: ")
                || err.startsWith("WhatsApp voice send failed: ")) {
            String detail = err.substring(err.indexOf(": ") + 2);
            String cleaned = friendlySendError(detail, null);
            return err.equals(cleaned) || detail.equals(cleaned)
                    ? "WhatsApp could not send this message. The customer did not receive it. "
                            + "Check the WhatsApp connection in Dashboard, then Retry send."
                    : cleaned;
        }
        return err;
    }

    /** Digits-with-country-code form Meta expects; unchanged when unparseable. */
    static String canonicalRecipient(String raw) {
        if (com.clinicbot.util.WhatsAppIdentity.isBsuid(raw)) {
            return raw.trim();
        }
        String canonical = PhoneNumbers.canonical(raw);
        return canonical == null ? (raw == null ? "" : raw.trim()) : canonical;
    }

    public boolean mockEnabled() {
        return appProperties.getMockMeta().isEnabled();
    }

    public boolean tokenConfigured() {
        String token = metaProperties.getWhatsapp().getAccessToken();
        return token != null && !token.trim().isEmpty() && !"changeme".equalsIgnoreCase(token.trim());
    }

    /** Estimated Meta per-message fee in RM for a template category (config, not billing). */
    public double rateRm(String category) {
        String c = category == null ? "" : category.trim().toUpperCase();
        if ("UTILITY".equals(c)) {
            return metaProperties.getWhatsapp().getUtilityRateRm();
        }
        if ("AUTHENTICATION".equals(c)) {
            return metaProperties.getWhatsapp().getAuthenticationRateRm();
        }
        return metaProperties.getWhatsapp().getMarketingRateRm();
    }

    public String fallbackWabaId() {
        String id = metaProperties.getWhatsapp().getWabaId();
        return id == null || id.trim().isEmpty() ? null : id.trim();
    }

    /**
     * Sends one approved template message. Returns Meta's wamid so delivery/read
     * webhooks can be matched back to the campaign recipient.
     */
    public String sendTemplate(String phoneNumberId, String rawToWaUser, String templateName,
                               String language, java.util.List<String> variables) {
        String toWaUser = canonicalRecipient(rawToWaUser);
        if (appProperties.getMockMeta().isEnabled()) {
            log.warn("[MOCK META] template send skipped — APP_MOCK_META=true. to={} template={}",
                    toWaUser, templateName);
            return "mock." + System.nanoTime() + "." + safe(toWaUser);
        }
        Tenant sendTenant = resolveTenant(phoneNumberId);
        requireTokenAndPhone(phoneNumberId, sendTenant);
        try {
            String url = metaProperties.getWhatsapp().getApiBase()
                    + "/" + phoneNumberId.trim() + "/messages";
            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            putRecipient(body, toWaUser);
            body.put("type", "template");
            ObjectNode template = body.putObject("template");
            template.put("name", templateName);
            template.putObject("language").put("code", language == null || language.trim().isEmpty() ? "en" : language.trim());
            if (variables != null && !variables.isEmpty()) {
                com.fasterxml.jackson.databind.node.ArrayNode components = template.putArray("components");
                ObjectNode bodyComponent = components.addObject();
                bodyComponent.put("type", "body");
                com.fasterxml.jackson.databind.node.ArrayNode parameters = bodyComponent.putArray("parameters");
                for (String variable : variables) {
                    ObjectNode param = parameters.addObject();
                    param.put("type", "text");
                    param.put("text", variable == null ? "" : variable);
                }
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(tokenFor(sendTenant));
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class);
            JsonNode messages = objectMapper.readTree(response.getBody()).path("messages");
            String wamid = messages.isArray() && messages.size() > 0 ? messages.get(0).path("id").asText("") : "";
            log.info("WhatsApp template ok phoneNumberId={} to={} template={} wamid={}",
                    phoneNumberId, toWaUser, templateName, wamid);
            return wamid;
        } catch (RestClientResponseException e) {
            String err = graphError(e.getResponseBodyAsString());
            log.error("WhatsApp template send failed to={} template={} http={} detail={}",
                    toWaUser, templateName, e.getRawStatusCode(), err);
            throw new IllegalStateException("WhatsApp template send failed: " + friendlySendError(err, toWaUser), e);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("WhatsApp template send failed", e);
        }
    }

    public JsonNode listTemplates(Tenant tenant, String wabaId) {
        return listTemplates(wabaId, tokenFor(tenant));
    }

    /** Lists templates on a WhatsApp Business Account. Throws with Meta's reason on failure. */
    public JsonNode listTemplates(String wabaId) {
        return listTemplates(wabaId, tokenFor(null));
    }

    private JsonNode listTemplates(String wabaId, String token) {
        if (appProperties.getMockMeta().isEnabled()) {
            throw new IllegalStateException("Mock Meta is on (APP_MOCK_META=true), so templates cannot sync.");
        }
        if (wabaId == null || wabaId.trim().isEmpty()) {
            throw new IllegalStateException("WhatsApp Business Account id (META_WABA_ID) is not set, so templates cannot sync from Meta.");
        }
        if (token == null || token.isEmpty() || "changeme".equalsIgnoreCase(token)) {
            throw new IllegalStateException("WhatsApp access token is not set for this company");
        }
        String url = metaProperties.getWhatsapp().getApiBase() + "/" + wabaId.trim()
                + "/message_templates?limit=200&fields=name,status,category,language,components,rejected_reason";
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET,
                    new HttpEntity<String>(headers), String.class);
            return objectMapper.readTree(response.getBody()).path("data");
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Meta template sync failed: " + graphError(e.getResponseBodyAsString()), e);
        } catch (Exception e) {
            throw new IllegalStateException("Meta template sync failed", e);
        }
    }

    /**
     * Submits a new template to Meta for approval. Returns Meta's template id.
     * Approval is Meta's decision and usually takes minutes to a day.
     */
    public String createTemplate(Tenant tenant, String wabaId, String name, String language,
                                 String category, String bodyText, java.util.List<String> buttons) {
        return createTemplate(wabaId, name, language, category, bodyText, buttons, tokenFor(tenant));
    }

    public String createTemplate(String wabaId, String name, String language, String category,
                                 String bodyText, java.util.List<String> buttons) {
        return createTemplate(wabaId, name, language, category, bodyText, buttons, tokenFor(null));
    }

    private String createTemplate(String wabaId, String name, String language, String category,
                                  String bodyText, java.util.List<String> buttons, String token) {
        if (appProperties.getMockMeta().isEnabled()) {
            throw new IllegalStateException("Mock Meta is on (APP_MOCK_META=true), so the template was saved locally only.");
        }
        if (wabaId == null || wabaId.trim().isEmpty()) {
            throw new IllegalStateException("WhatsApp Business Account id (META_WABA_ID) is not set, so the template was saved locally only.");
        }
        if (token == null || token.isEmpty() || "changeme".equalsIgnoreCase(token)) {
            throw new IllegalStateException("WhatsApp access token is not set for this company");
        }
        try {
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("name", name);
            payload.put("language", language == null || language.trim().isEmpty() ? "en" : language.trim());
            payload.put("category", category == null ? "MARKETING" : category.trim().toUpperCase());
            com.fasterxml.jackson.databind.node.ArrayNode components = payload.putArray("components");
            ObjectNode bodyComponent = components.addObject();
            bodyComponent.put("type", "BODY");
            bodyComponent.put("text", bodyText == null ? "" : bodyText);
            int vars = com.clinicbot.domain.WaTemplate.countVariables(bodyText);
            if (vars > 0) {
                ObjectNode example = bodyComponent.putObject("example");
                com.fasterxml.jackson.databind.node.ArrayNode rows = example.putArray("body_text");
                com.fasterxml.jackson.databind.node.ArrayNode row = rows.addArray();
                for (int i = 0; i < vars; i++) {
                    row.add("Example");
                }
            }
            if (buttons != null && !buttons.isEmpty()) {
                ObjectNode buttonComponent = components.addObject();
                buttonComponent.put("type", "BUTTONS");
                com.fasterxml.jackson.databind.node.ArrayNode list = buttonComponent.putArray("buttons");
                for (String label : buttons) {
                    if (label == null || label.trim().isEmpty()) {
                        continue;
                    }
                    ObjectNode button = list.addObject();
                    button.put("type", "QUICK_REPLY");
                    button.put("text", label.trim());
                }
            }
            String url = metaProperties.getWhatsapp().getApiBase() + "/" + wabaId.trim() + "/message_templates";
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(payload.toString(), headers), String.class);
            return objectMapper.readTree(response.getBody()).path("id").asText("");
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Meta rejected the template submission: " + graphError(e.getResponseBodyAsString()), e);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Meta template submission failed", e);
        }
    }

    private void requireTokenAndPhone(String phoneNumberId, Tenant tenant) {
        if (!tokenConfiguredFor(tenant)) {
            throw new IllegalStateException("WhatsApp access token is not set for this company");
        }
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
            throw new IllegalStateException("WhatsApp phone_number_id is missing");
        }
    }

    /**
     * Downloads one WhatsApp voice or audio attachment. The Graph media URL is short-lived
     * and is not returned to the caller.
     */
    public WhatsAppMedia downloadMedia(String mediaId) {
        if (mediaId == null || mediaId.trim().isEmpty()) {
            throw new IllegalArgumentException("That voice message has no audio.");
        }
        if (appProperties.getMockMeta().isEnabled()) {
            throw new IllegalStateException("Voice messages need a live WhatsApp connection.");
        }
        String token = metaProperties.getWhatsapp().getAccessToken();
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            throw new IllegalStateException("META_ACCESS_TOKEN is not set on the server");
        }
        String metaUrl = metaProperties.getWhatsapp().getApiBase() + "/" + mediaId.trim();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token.trim());
        ResponseEntity<String> meta;
        try {
            meta = restTemplate.exchange(metaUrl, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("WhatsApp media lookup failed: " + graphError(e.getResponseBodyAsString()), e);
        }
        String[] located = mediaLocator(meta.getBody());
        byte[] bytes = readAudio(located[0], token.trim());
        WhatsAppMedia media = new WhatsAppMedia();
        media.setBytes(bytes);
        media.setMimeType(located[1]);
        return media;
    }

    /** {@code [downloadUrl, mime]}. The download URL is not logged by this method. */
    static String[] mediaLocator(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("WhatsApp did not return the voice file.");
        }
        try {
            JsonNode node = new ObjectMapper().readTree(json);
            String url = node.path("url").asText("");
            String mime = node.path("mime_type").asText("");
            long size = node.path("file_size").asLong(0L);
            if (url.isEmpty()) {
                throw new IllegalArgumentException("WhatsApp did not return the voice file.");
            }
            if (size > MAX_AUDIO_BYTES) {
                throw new IllegalArgumentException("That voice message is too long.");
            }
            return new String[] {url, mime};
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("WhatsApp did not return the voice file.");
        }
    }

    private byte[] readAudio(String url, String token) {
        String current = url;
        try {
            for (int hop = 0; hop < 3; hop++) {
                HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("Authorization", "Bearer " + token);
                conn.setRequestProperty("User-Agent", "FunnelAI");
                int status = conn.getResponseCode();
                if (status >= 300 && status < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.trim().isEmpty()) {
                        throw new IllegalStateException("WhatsApp media download was redirected with no location.");
                    }
                    current = absolute(current, loc.trim());
                    continue;
                }
                if (status >= 400) {
                    conn.disconnect();
                    throw new IllegalStateException("WhatsApp media download failed: HTTP " + status);
                }
                InputStream in = conn.getInputStream();
                try {
                    return readLimited(in, MAX_AUDIO_BYTES);
                } finally {
                    in.close();
                    conn.disconnect();
                }
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp media download failed", ex);
        }
        throw new IllegalStateException("WhatsApp media download was redirected too many times.");
    }

    static String absolute(String current, String location) {
        if (location.startsWith("http://") || location.startsWith("https://")) {
            return location;
        }
        try {
            return new URL(new URL(current), location).toString();
        } catch (Exception ex) {
            return location;
        }
    }

    static byte[] readLimited(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > max) {
                throw new IllegalArgumentException("That voice message is too long.");
            }
            out.write(buf, 0, n);
        }
        if (out.size() == 0) {
            throw new IllegalArgumentException("That voice message is empty.");
        }
        return out.toByteArray();
    }

    public boolean verifyWebhook(String mode, String token, String challenge) {
        return "subscribe".equals(mode)
                && metaProperties.getWhatsapp().getVerifyToken() != null
                && metaProperties.getWhatsapp().getVerifyToken().equals(token)
                && challenge != null;
    }

    private Tenant resolveTenant(String phoneNumberId) {
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
            return null;
        }
        return tenantRepository.findByMetaPhoneNumberId(phoneNumberId.trim()).orElse(null);
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    private String graphError(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "empty Graph body";
        }
        try {
            JsonNode err = objectMapper.readTree(raw).path("error");
            if (err.isMissingNode() || err.isNull()) {
                return raw.length() > 240 ? raw.substring(0, 240) : raw;
            }
            int code = err.path("code").asInt(0);
            String message = err.path("message").asText("");
            String details = err.path("error_data").path("details").asText("");
            if (details.isEmpty()) {
                details = err.path("error_user_msg").asText("");
            }
            StringBuilder out = new StringBuilder();
            if (code != 0) {
                out.append('(').append('#').append(code).append(')');
            }
            if (!message.isEmpty()) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(message);
            }
            if (!details.isEmpty()) {
                out.append(" — ").append(details);
            }
            return out.length() > 0 ? out.toString() : raw;
        } catch (Exception ex) {
            return raw.length() > 240 ? raw.substring(0, 240) : raw;
        }
    }
}
