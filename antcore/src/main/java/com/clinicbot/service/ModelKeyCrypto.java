package com.clinicbot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM encryption for company (BYOK) model keys at rest.
 *
 * Stored form: {@code enc:v1:<base64 iv>:<base64 ciphertext>} where v1 means the
 * dedicated {@code MODEL_KEY_ENCRYPTION_KEY} env secret. When that env var is not
 * set yet, v0 derives from the existing {@code META_APP_SECRET} app secret so keys
 * are still encrypted; adding MODEL_KEY_ENCRYPTION_KEY later re-encrypts v0 rows
 * to v1 on startup (decrypt accepts both). Secrets are never logged or returned.
 *
 * ECS: add {@code MODEL_KEY_ENCRYPTION_KEY=<long random value>} to the app .env.
 * Do not change/remove it afterwards or saved keys cannot be decrypted.
 */
@Component
public class ModelKeyCrypto {

    static final String PREFIX_V1 = "enc:v1:";
    static final String PREFIX_V0 = "enc:v0:";

    private final String dedicatedSecret;
    private final String fallbackSecret;
    private final SecureRandom random = new SecureRandom();

    public ModelKeyCrypto(
            @Value("${app.model-key-encryption-key:}") String dedicatedSecret,
            @Value("${meta.whatsapp.app-secret:}") String fallbackSecret) {
        this.dedicatedSecret = usable(dedicatedSecret) ? dedicatedSecret.trim() : "";
        this.fallbackSecret = usable(fallbackSecret) ? fallbackSecret.trim() : "";
    }

    private static boolean usable(String secret) {
        return secret != null && secret.trim().length() >= 8
                && !"changeme".equalsIgnoreCase(secret.trim());
    }

    public boolean hasDedicatedKey() {
        return !dedicatedSecret.isEmpty();
    }

    public boolean canEncrypt() {
        return hasDedicatedKey() || !fallbackSecret.isEmpty();
    }

    public static boolean isEncrypted(String stored) {
        return stored != null && (stored.startsWith(PREFIX_V1) || stored.startsWith(PREFIX_V0));
    }

    /** True for legacy plaintext, or v0 rows once the dedicated key is available. */
    public boolean needsMigration(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return false;
        }
        if (!isEncrypted(stored)) {
            return true;
        }
        return stored.startsWith(PREFIX_V0) && hasDedicatedKey();
    }

    public String encrypt(String plaintext) {
        if (!canEncrypt()) {
            throw new IllegalStateException(
                    "Server encryption key is not configured. Set MODEL_KEY_ENCRYPTION_KEY in the server .env, then save the key again.");
        }
        boolean v1 = hasDedicatedKey();
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(v1 ? dedicatedSecret : fallbackSecret, v1),
                    new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return (v1 ? PREFIX_V1 : PREFIX_V0)
                    + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(ct);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not encrypt the API key on the server.");
        }
    }

    /** Decrypts enc:v0/v1 rows. Legacy plaintext is returned as-is (migrated on startup). */
    public String decrypt(String stored) {
        if (stored == null) {
            return "";
        }
        String value = stored.trim();
        if (!isEncrypted(value)) {
            return value;
        }
        boolean v1 = value.startsWith(PREFIX_V1);
        String secret = v1 ? dedicatedSecret : fallbackSecret;
        if (secret.isEmpty()) {
            throw new IllegalStateException(v1
                    ? "MODEL_KEY_ENCRYPTION_KEY is missing on the server, so saved keys cannot be read."
                    : "META_APP_SECRET changed or is missing, so saved keys cannot be read. Set MODEL_KEY_ENCRYPTION_KEY and re-save keys.");
        }
        try {
            String[] parts = value.substring((v1 ? PREFIX_V1 : PREFIX_V0).length()).split(":");
            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] ct = Base64.getDecoder().decode(parts[1]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(secret, v1), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Saved API key could not be decrypted. Re-save the key in AI Engine Hub.");
        }
    }

    private static SecretKeySpec key(String secret, boolean v1) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] digest = sha.digest(("antcore-model-key-" + (v1 ? "v1:" : "v0:") + secret)
                .getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(digest, "AES");
    }
}
