package com.clinicbot.service;

import com.clinicbot.config.WalletProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

/**
 * Signed wallet tokens. One format for customer Add-to-Wallet links
 * (purpose "add") and the QR barcode inside the pass (purpose "redeem",
 * bound to one card row so an old screenshot cannot redeem a later cycle).
 * HMAC-SHA256 over the payload; verification is constant-time and checks
 * purpose + expiry. The secret is WALLET_TOKEN_SECRET, falling back to the
 * existing server secrets so prod works before the dedicated env is added.
 */
@Service
public class WalletTokenService {

    public static final String PURPOSE_ADD = "add";
    public static final String PURPOSE_REDEEM = "redeem";
    static final String PREFIX = "aw1.";
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Env WALLET_TOKEN_SECRET, else legacy fallback (model/meta secret). */
    private final String secret;
    private final SecureRandom random = new SecureRandom();
    private WalletConfigService configService;

    /**
     * DB/auto-generated token secret from the admin Wallet setup page.
     * Setter injection avoids a constructor cycle; when present it wins for
     * signing, and the legacy secret still verifies already-issued links.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setConfigService(WalletConfigService configService) {
        this.configService = configService;
    }

    String activeSecret() {
        if (configService != null) {
            String fromConfig = configService.tokenSecret();
            if (usable(fromConfig)) return fromConfig.trim();
        }
        return secret;
    }

    private String legacySecret() {
        String active = activeSecret();
        return usable(secret) && !secret.equals(active) ? secret : "";
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WalletTokenService(WalletProperties properties,
                              @Value("${app.model-key-encryption-key:}") String modelKey,
                              @Value("${meta.whatsapp.app-secret:}") String metaSecret) {
        String chosen = usable(properties.getTokenSecret()) ? properties.getTokenSecret().trim()
                : usable(modelKey) ? modelKey.trim()
                : usable(metaSecret) ? metaSecret.trim() : "";
        this.secret = chosen;
    }

    /** Test / direct construction. */
    WalletTokenService(String secret) {
        this.secret = usable(secret) ? secret.trim() : "";
    }

    private static boolean usable(String value) {
        return value != null && value.trim().length() >= 8
                && !"changeme".equalsIgnoreCase(value.trim());
    }

    public boolean configured() {
        return !activeSecret().isEmpty();
    }

    public static class Claims {
        public String purpose;
        public Long tenantId;
        public String waUser;
        public String programId;
        public Long cardId;
        public long expiresAt;
    }

    public String sign(String purpose, Long tenantId, String waUser, String programId,
                       Long cardId, long ttlSeconds) {
        requireSecret();
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        String payload = "{\"v\":1,\"p\":" + quote(purpose)
                + ",\"t\":" + tenantId
                + ",\"w\":" + quote(waUser)
                + ",\"g\":" + quote(programId)
                + ",\"c\":" + (cardId == null ? "null" : cardId)
                + ",\"exp\":" + exp
                + ",\"n\":" + quote(randomHex(8)) + "}";
        String body = b64(payload.getBytes(StandardCharsets.UTF_8));
        return PREFIX + body + "." + b64(hmac(body));
    }

    /** Throws IllegalArgumentException with a customer-safe message on any failure. */
    public Claims verify(String token, String purpose) {
        requireSecret();
        if (token == null || !token.trim().startsWith(PREFIX)) {
            throw new IllegalArgumentException("This wallet code is not valid.");
        }
        String[] parts = token.trim().substring(PREFIX.length()).split("\\.");
        if (parts.length != 2) {
            throw new IllegalArgumentException("This wallet code is not valid.");
        }
        byte[] expected = hmac(parts[0]);
        String legacy = legacySecret();
        byte[] given;
        try {
            given = Base64.getUrlDecoder().decode(parts[1]);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("This wallet code is not valid.");
        }
        if (!MessageDigest.isEqual(expected, given)
                && (legacy.isEmpty() || !MessageDigest.isEqual(hmac(legacy, parts[0]), given))) {
            throw new IllegalArgumentException("This wallet code is not valid.");
        }
        try {
            JsonNode node = JSON.readTree(Base64.getUrlDecoder().decode(parts[0]));
            Claims claims = new Claims();
            claims.purpose = node.path("p").asText("");
            claims.tenantId = node.path("t").isNumber() ? node.path("t").asLong() : null;
            claims.waUser = node.path("w").asText("");
            claims.programId = node.path("g").asText("");
            claims.cardId = node.path("c").isNumber() ? node.path("c").asLong() : null;
            claims.expiresAt = node.path("exp").asLong(0);
            if (!purpose.equals(claims.purpose) || claims.tenantId == null
                    || claims.waUser.isEmpty() || claims.programId.isEmpty()) {
                throw new IllegalArgumentException("This wallet code is not valid.");
            }
            if (claims.expiresAt < Instant.now().getEpochSecond()) {
                throw new IllegalArgumentException("This wallet code has expired. Ask the team for a new link.");
            }
            return claims;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("This wallet code is not valid.");
        }
    }

    public static boolean looksLikeToken(String code) {
        return code != null && code.trim().startsWith(PREFIX);
    }

    /** 8 unambiguous characters shown as XXXX-XXXX. */
    public String newManualCode() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == 4) out.append('-');
            out.append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)]);
        }
        return out.toString();
    }

    public static String normalizeManualCode(String code) {
        return code == null ? "" : code.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Deterministic manual code for one card in one validity bucket, so the
     * customer landing page can show the same code on every visit while the
     * stored hash row controls expiry / single-use redeem.
     */
    public String derivedManualCode(String seed) {
        requireSecret();
        byte[] raw = hmac("manual-code:" + seed);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            if (i == 4) out.append('-');
            out.append(CODE_ALPHABET[(raw[i] & 0xff) % CODE_ALPHABET.length]);
        }
        return out.toString();
    }

    public String manualCodeHash(String code) {
        requireSecret();
        return sha256Hex(activeSecret() + ":manual:" + normalizeManualCode(code));
    }

    /** Current + legacy manual-code hashes, for scan lookup of older codes. */
    public java.util.List<String> manualCodeHashes(String code) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        out.add(manualCodeHash(code));
        String legacy = legacySecret();
        if (!legacy.isEmpty()) {
            out.add(sha256Hex(legacy + ":manual:" + normalizeManualCode(code)));
        }
        return out;
    }

    /** Stable per card cycle; the pass serial number. */
    public String serialNumber(Long tenantId, String waUser, String programId, Long cardId) {
        return "antcore-" + tenantId + "-"
                + sha256Hex(tenantId + "|" + waUser + "|" + programId + "|" + cardId).substring(0, 32);
    }

    /** PassKit authenticationToken, derived so it is never stored in plain text. */
    public String appleAuthToken(String serialNumber) {
        requireSecret();
        return hex(hmac("apple-auth:" + serialNumber));
    }

    public String authTokenHash(String authToken) {
        return sha256Hex("auth:" + authToken);
    }

    public boolean appleAuthMatches(String serialNumber, String presented) {
        if (presented == null || presented.trim().isEmpty() || !configured()) {
            return false;
        }
        if (MessageDigest.isEqual(
                appleAuthToken(serialNumber).getBytes(StandardCharsets.UTF_8),
                presented.trim().getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        String legacy = legacySecret();
        return !legacy.isEmpty() && MessageDigest.isEqual(
                hex(hmac(legacy, "apple-auth:" + serialNumber)).getBytes(StandardCharsets.UTF_8),
                presented.trim().getBytes(StandardCharsets.UTF_8));
    }

    private void requireSecret() {
        if (!configured()) {
            throw new IllegalStateException(
                    "Wallet links are not configured. Set WALLET_TOKEN_SECRET in the server .env.");
        }
    }

    private byte[] hmac(String value) {
        return hmac(activeSecret(), value);
    }

    private byte[] hmac(String key, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign wallet token.", ex);
        }
    }

    public static String sha256Hex(String value) {
        try {
            return hex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable.", ex);
        }
    }

    public static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) {
            out.append(String.format("%02x", b & 0xff));
        }
        return out.toString();
    }

    private String randomHex(int bytes) {
        byte[] raw = new byte[bytes];
        random.nextBytes(raw);
        return hex(raw);
    }

    static String b64(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    static String quote(String value) {
        if (value == null) return "\"\"";
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
}
