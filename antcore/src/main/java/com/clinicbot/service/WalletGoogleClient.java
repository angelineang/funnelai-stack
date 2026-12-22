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
        ResponseEntity<String> response = restTemplate.postForEntity(
                "https://oauth2.googleapis.com/token",
                new HttpEntity<MultiValueMap<String, String>>(form, headers), String.class);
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

    /** Insert the class if needed, then insert-or-patch the object. */
    public void upsert(Map<String, Object> loyaltyClass, Map<String, Object> loyaltyObject) {
        String classId = String.valueOf(loyaltyClass.get("id"));
        try {
            call(HttpMethod.GET, WALLET_API + "/loyaltyClass/" + classId, null);
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode().value() != 404) throw wrap(ex);
            call(HttpMethod.POST, WALLET_API + "/loyaltyClass", loyaltyClass);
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
                call(HttpMethod.POST, WALLET_API + "/loyaltyObject", loyaltyObject);
                return;
            }
            throw wrap(ex);
        }
    }

    private void call(HttpMethod method, String url, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken());
        headers.setContentType(MediaType.APPLICATION_JSON);
        restTemplate.exchange(url, method,
                new HttpEntity<Map<String, Object>>(body, headers), String.class);
    }

    private static IllegalStateException wrap(HttpStatusCodeException ex) {
        return new IllegalStateException(
                "Google Wallet API returned " + ex.getStatusCode().value() + ".");
    }
}
