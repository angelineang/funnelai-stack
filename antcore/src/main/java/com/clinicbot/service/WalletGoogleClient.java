package com.clinicbot.service;

import com.clinicbot.config.WalletProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Google Wallet REST + Save-to-Wallet JWT. The service-account JSON arrives
 * base64-encoded in GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64; its private
 * key signs both the OAuth bearer JWT (walletobject scope) and the
 * savetowallet JWT the customer opens. No key material is logged.
 */
@Service
public class WalletGoogleClient {

    static final String WALLET_API = "https://walletobjects.googleapis.com/walletobjects/v1";
    static final String SAVE_URL = "https://pay.google.com/gp/v/save/";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Google API failure with sanitized admin diagnostic (no secrets/tokens). */
    public static class GoogleApiException extends IllegalStateException {
        public final String diagnostic;
        GoogleApiException(String diagnostic) { super(diagnostic); this.diagnostic = diagnostic; }
    }

    private final WalletProperties properties;
    private final RestTemplate restTemplate;
    private String cachedToken = "";
    private long cachedTokenExp = 0;

    public WalletGoogleClient(WalletProperties properties, RestTemplate restTemplate) {
        this.properties = properties;
        this.restTemplate = restTemplate;
    }

    public static class ServiceAccount {
        public String email;
        public String privateKeyPem;
    }

    public ServiceAccount serviceAccount() {
        String encoded = properties.getGoogle().getServiceAccountJsonBase64();
        try {
            byte[] raw = Base64.getDecoder().decode(encoded.trim());
            JsonNode node = JSON.readTree(raw);
            ServiceAccount account = new ServiceAccount();
            account.email = node.path("client_email").asText("");
            account.privateKeyPem = node.path("private_key").asText("");
            if (account.email.isEmpty() || account.privateKeyPem.isEmpty()) {
                throw new IllegalStateException(
                        "Google Wallet service account JSON is missing client_email/private_key.");
            }
            return account;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64 is not valid base64 service-account JSON.");
        }
    }

    /** RS256 JWT: header.payload.signature, all base64url without padding. */
    static String signRs256(Map<String, Object> claims, String privateKeyPem) {
        try {
            String header = WalletTokenService.b64(
                    "{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String payload = WalletTokenService.b64(JSON.writeValueAsBytes(claims));
            String signingInput = header + "." + payload;
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(rsaKey(privateKeyPem));
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            return signingInput + "." + WalletTokenService.b64(signature.sign());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign Google Wallet JWT.", ex);
        }
    }

    static PrivateKey rsaKey(String pem) throws Exception {
        String body = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(body);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    /** Save link carrying the class + object so Google creates them on save. */
    public String saveUrl(Map<String, Object> loyaltyClass, Map<String, Object> loyaltyObject,
                          String origin) {
        ServiceAccount account = serviceAccount();
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("loyaltyClasses", java.util.Collections.singletonList(loyaltyClass));
        payload.put("loyaltyObjects", java.util.Collections.singletonList(loyaltyObject));
        Map<String, Object> claims = new LinkedHashMap<String, Object>();
        claims.put("iss", account.email);
        claims.put("aud", "google");
        claims.put("typ", "savetowallet");
        claims.put("iat", Long.valueOf(Instant.now().getEpochSecond()));
        claims.put("origins", java.util.Collections.singletonList(origin));
        claims.put("payload", payload);
        return SAVE_URL + signRs256(claims, account.privateKeyPem);
    }

    synchronized String accessToken() {
        long now = Instant.now().getEpochSecond();
        if (!cachedToken.isEmpty() && cachedTokenExp > now + 60) {
            return cachedToken;
        }
        ServiceAccount account = serviceAccount();
        Map<String, Object> claims = new LinkedHashMap<String, Object>();
        claims.put("iss", account.email);
        claims.put("scope", "https://www.googleapis.com/auth/wallet_object.issuer");
        claims.put("aud", "https://oauth2.googleapis.com/token");
        claims.put("iat", Long.valueOf(now));
        claims.put("exp", Long.valueOf(now + 3600));
        String assertion = signRs256(claims, account.privateKeyPem);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        ResponseEntity<String> response;
        try {
            response = restTemplate.postForEntity(
                    "https://oauth2.googleapis.com/token",
                    new HttpEntity<MultiValueMap<String, String>>(form, headers), String.class);
        } catch (HttpStatusCodeException ex) {
            throw wrap("OAuth token exchange", ex);
        }
        try {
            JsonNode node = JSON.readTree(response.getBody() == null ? "{}" : response.getBody());
            cachedToken = node.path("access_token").asText("");
            cachedTokenExp = now + node.path("expires_in").asLong(3600);
        } catch (Exception ex) {
            throw new IllegalStateException("Google Wallet token response could not be read.");
        }
        if (cachedToken.isEmpty()) {
            throw new IllegalStateException("Google Wallet access token was not granted.");
        }
        return cachedToken;
    }

    /** Insert the class if needed (patch it if present so required fields
     *  like programLogo and design changes reach Google), then the object. */
    public void upsert(Map<String, Object> loyaltyClass, Map<String, Object> loyaltyObject) {
        String classId = String.valueOf(loyaltyClass.get("id"));
        boolean exists;
        try {
            call(HttpMethod.GET, WALLET_API + "/loyaltyClass/" + classId, null);
            exists = true;
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() != 404) throw wrap("GET loyaltyClass", ex);
            exists = false;
        }
        try {
            if (exists) {
                call(HttpMethod.PATCH, WALLET_API + "/loyaltyClass/" + classId, loyaltyClass);
            } else {
                call(HttpMethod.POST, WALLET_API + "/loyaltyClass", loyaltyClass);
            }
        } catch (HttpStatusCodeException ex) {
            // A concurrent first Add may have created it between GET and POST.
            if (!exists && ex.getStatusCode().value() == 409) {
                try { call(HttpMethod.PATCH, WALLET_API + "/loyaltyClass/" + classId, loyaltyClass); }
                catch (HttpStatusCodeException patchEx) {
                    throw wrap("PATCH loyaltyClass (update class)", patchEx);
                }
            } else {
                throw wrap(exists ? "PATCH loyaltyClass (update class)"
                        : "POST loyaltyClass (create class)", ex);
            }
        }
        patchObject(loyaltyObject, true);
    }

    /** Balance/status update after a stamp or redeem. */
    public void patchObject(Map<String, Object> loyaltyObject) {
        patchObject(loyaltyObject, false);
    }

    private void patchObject(Map<String, Object> loyaltyObject, boolean createIfMissing) {
        String objectId = String.valueOf(loyaltyObject.get("id"));
        try {
            call(HttpMethod.PATCH, WALLET_API + "/loyaltyObject/" + objectId, loyaltyObject);
        } catch (HttpStatusCodeException ex) {
            if (createIfMissing && ex.getStatusCode().value() == 404) {
                try { call(HttpMethod.POST, WALLET_API + "/loyaltyObject", loyaltyObject); }
                catch (HttpStatusCodeException postEx) { throw wrap("POST loyaltyObject (create object)", postEx); }
                return;
            }
            throw wrap("PATCH loyaltyObject", ex);
        }
    }

    /** Admin diagnostic: can this service account list classes for the issuer? */
    public int probeIssuer(String issuerId) {
        try {
            ResponseEntity<String> r = exchange(HttpMethod.GET,
                    WALLET_API + "/loyaltyClass?issuerId=" + issuerId.trim(), null);
            JsonNode node = JSON.readTree(r.getBody() == null ? "{}" : r.getBody());
            return node.path("resources").isArray() ? node.path("resources").size() : 0;
        } catch (HttpStatusCodeException ex) {
            throw wrap("GET loyaltyClass list for issuer", ex);
        } catch (GoogleApiException ex) { throw ex; }
        catch (Exception ex) { throw new GoogleApiException("Google Wallet issuer probe could not be read."); }
    }

    private void call(HttpMethod method, String url, Map<String, Object> body) {
        exchange(method, url, body);
    }

    private ResponseEntity<String> exchange(HttpMethod method, String url, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(url, method,
                new HttpEntity<Map<String, Object>>(body, headers), String.class);
    }

    static GoogleApiException wrap(String operation, HttpStatusCodeException ex) {
        return new GoogleApiException(diagnostic(operation, ex.getStatusCode().value(),
                ex.getResponseBodyAsString()));
    }

    /** Exact Google reason, sanitized: status/reason/message only, length-capped,
     *  emails and long token-like strings redacted. Admin/log use only. */
    static String diagnostic(String operation, int httpStatus, String body) {
        String status = "", reason = "", message = "", violations = "";
        try {
            JsonNode err = JSON.readTree(body == null ? "{}" : body).path("error");
            if (err.isTextual()) { message = err.asText(""); }
            status = err.path("status").asText("");
            message = err.path("message").asText(message);
            JsonNode errors = err.path("errors");
            if (errors.isArray() && errors.size() > 0) reason = errors.get(0).path("reason").asText("");
            JsonNode details = err.path("details");
            if (details.isArray()) {
                StringBuilder found = new StringBuilder();
                for (JsonNode detail : details) {
                    if (reason.isEmpty()) reason = detail.path("reason").asText("");
                    JsonNode list = detail.path("violations");
                    if (list.isArray()) {
                        for (JsonNode violation : list) {
                            String field = violation.path("field").asText("");
                            String description = violation.path("description").asText("");
                            if (field.isEmpty() && description.isEmpty()) continue;
                            if (found.length() > 0) found.append("; ");
                            found.append(field);
                            if (!description.isEmpty()) {
                                found.append(field.isEmpty() ? "" : ": ").append(description);
                            }
                        }
                    }
                }
                violations = found.toString();
            }
        } catch (Exception ignored) { }
        StringBuilder out = new StringBuilder("Google Wallet ").append(operation)
                .append(" failed HTTP ").append(httpStatus);
        if (!status.isEmpty()) out.append(" ").append(sanitize(status));
        if (!reason.isEmpty()) out.append(" reason=").append(sanitize(reason));
        if (!message.isEmpty()) out.append(": ").append(sanitize(message));
        if (!violations.isEmpty()) out.append(" Field violations: ").append(sanitize(violations));
        if (httpStatus == 403) out.append(" Likely fix: invite the service-account email as Admin"
                + " in Google Pay & Wallet console for this issuer, enable Google Wallet API"
                + " in its Google Cloud project, and request publishing access (demo mode"
                + " restricts passes to test users).");
        return out.toString();
    }

    private static String sanitize(String value) {
        String cleaned = value.replaceAll("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+", "[email]")
                .replaceAll("[-A-Za-z0-9_]{40,}", "[redacted]").trim();
        return cleaned.length() > 300 ? cleaned.substring(0, 300) : cleaned;
    }
}
