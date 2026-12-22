package com.clinicbot.service;

import com.clinicbot.config.PushProperties;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformSettingRepository;
import com.clinicbot.repository.PushSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VAPID keys without manual secret pasting.
 *
 * Resolution order:
 *  1. Env pair (WEB_PUSH_VAPID_PUBLIC_KEY / _PRIVATE_KEY) when both are set
 *     and valid — env always wins and is never copied into the DB.
 *  2. DB pair in platform_setting: generated once (P-256), public key stored
 *     plain (it is public), private scalar stored AES-256-GCM encrypted via
 *     ModelKeyCrypto (MODEL_KEY_ENCRYPTION_KEY, else META_APP_SECRET).
 *  3. Neither available and encryption impossible -> configured=false with the
 *     missing encryption env name. Keys are never stored in plaintext and
 *     never generated ephemerally (that would silently break subscriptions
 *     on every restart).
 *
 * Rotating the DB pair invalidates every existing push subscription (they are
 * bound to the old applicationServerKey), so rotation deletes them and the UI
 * warns devices must re-enable push. Env-managed keys cannot rotate here.
 */
@Service
public class VapidKeyService {

    private static final Logger log = LoggerFactory.getLogger(VapidKeyService.class);
    public static final String DEFAULT_SUBJECT = "mailto:admin@antcore.ai";
    public static final String ROTATION_WARNING =
            "Rotating the VAPID key invalidates every existing push subscription. "
                    + "All devices must re-enable push notifications afterwards.";

    private final PushProperties properties;
    private final PlatformSettingRepository settingRepository;
    private final PushSubscriptionRepository subscriptionRepository;
    private final ModelKeyCrypto crypto;

    private volatile Keys cached;

    public static class Keys {
        public final String publicKey;
        public final String privateKey;
        public final String subject;
        /** env | db | none */
        public final String source;
        public final Instant createdAt;

        Keys(String publicKey, String privateKey, String subject, String source, Instant createdAt) {
            this.publicKey = publicKey;
            this.privateKey = privateKey;
            this.subject = subject;
            this.source = source;
            this.createdAt = createdAt;
        }

        public boolean configured() {
            return validPair(publicKey, privateKey);
        }
    }

    @Autowired
    public VapidKeyService(PushProperties properties,
                           PlatformSettingRepository settingRepository,
                           PushSubscriptionRepository subscriptionRepository,
                           ModelKeyCrypto crypto) {
        this.properties = properties;
        this.settingRepository = settingRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.crypto = crypto;
    }

    /** Env-only resolver for unit tests / no-DB contexts. */
    VapidKeyService(PushProperties properties) {
        this(properties, null, null, null);
    }

    static boolean validPair(String publicKey, String privateKey) {
        try {
            if (publicKey == null || privateKey == null) return false;
            byte[] pub = WebPushService.base64UrlDecode(publicKey.trim());
            byte[] priv = WebPushService.base64UrlDecode(privateKey.trim());
            return pub.length == 65 && pub[0] == 4 && priv.length == 32;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private String subject() {
        String subject = properties.getVapidSubject() == null ? "" : properties.getVapidSubject().trim();
        return subject.isEmpty() || "changeme".equalsIgnoreCase(subject) ? DEFAULT_SUBJECT : subject;
    }

    private boolean envPairPresent() {
        return PushProperties.present(properties.getVapidPublicKey())
                && PushProperties.present(properties.getVapidPrivateKey());
    }

    /** Resolve (and if needed auto-generate + persist) the active VAPID pair. */
    @Transactional
    public synchronized Keys keys() {
        if (envPairPresent()) {
            String pub = properties.getVapidPublicKey().trim();
            String priv = properties.getVapidPrivateKey().trim();
            if (validPair(pub, priv)) {
                return new Keys(pub, priv, subject(), "env", null);
            }
            log.warn("Env VAPID pair is malformed; falling back to DB pair");
        }
        if (cached != null && cached.configured()) {
            return cached;
        }
        if (settingRepository == null) {
            return new Keys("", "", subject(), "none", null);
        }
        PlatformSetting row = settingRepository.findById(PlatformSetting.ROW_ID).orElse(null);
        if (row != null && row.getVapidPublicKey() != null && row.getVapidPrivateKeyEnc() != null) {
            try {
                String priv = crypto == null ? "" : crypto.decrypt(row.getVapidPrivateKeyEnc());
                if (validPair(row.getVapidPublicKey(), priv)) {
                    cached = new Keys(row.getVapidPublicKey().trim(), priv.trim(), subject(), "db",
                            row.getVapidCreatedAt());
                    return cached;
                }
                log.warn("Stored VAPID pair is invalid; regenerating (subscriptions will need re-enable)");
            } catch (RuntimeException ex) {
                log.warn("Stored VAPID private key cannot be decrypted: {}", ex.getMessage());
                return new Keys("", "", subject(), "none", row.getVapidCreatedAt());
            }
        }
        if (crypto == null || !crypto.canEncrypt()) {
            return new Keys("", "", subject(), "none", null);
        }
        Keys generated = generate();
        if (row == null) {
            row = new PlatformSetting();
        }
        row.setVapidPublicKey(generated.publicKey);
        row.setVapidPrivateKeyEnc(crypto.encrypt(generated.privateKey));
        row.setVapidCreatedAt(generated.createdAt);
        settingRepository.save(row);
        cached = generated;
        log.info("Auto-generated VAPID key pair and stored it encrypted in platform_setting");
        return generated;
    }

    static Keys generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
            KeyPair pair = generator.generateKeyPair();
            byte[] publicPoint = WebPushService.encodePoint(((ECPublicKey) pair.getPublic()).getW());
            byte[] scalar = scalarBytes(((ECPrivateKey) pair.getPrivate()).getS().toByteArray());
            return new Keys(WebPushService.base64UrlEncode(publicPoint),
                    WebPushService.base64UrlEncode(scalar), DEFAULT_SUBJECT, "db", Instant.now());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not generate VAPID keys.");
        }
    }

    static byte[] scalarBytes(byte[] raw) {
        byte[] scalar = new byte[32];
        int len = Math.min(32, raw.length);
        System.arraycopy(raw, raw.length - len, scalar, 32 - len, len);
        return scalar;
    }

    public boolean configured() {
        return keys().configured();
    }

    public String publicKey() {
        Keys keys = keys();
        return keys.configured() ? keys.publicKey : "";
    }

    /** What is still missing when push cannot run. Empty when configured. */
    public List<String> missing() {
        if (configured()) return new ArrayList<String>();
        List<String> missing = new ArrayList<String>();
        if (crypto == null || !crypto.canEncrypt()) {
            missing.add("MODEL_KEY_ENCRYPTION_KEY (or META_APP_SECRET) to encrypt the auto-generated VAPID key");
        } else {
            missing.add("VAPID key generation failed — check server logs");
        }
        return missing;
    }

    public Map<String, Object> status() {
        Keys keys = keys();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("configured", Boolean.valueOf(keys.configured()));
        out.put("vapidPublicKey", keys.configured() ? keys.publicKey : "");
        out.put("vapidSource", keys.source);
        out.put("vapidCreatedAt", keys.createdAt == null ? null : keys.createdAt.toString());
        out.put("missing", missing());
        out.put("rotationWarning", ROTATION_WARNING);
        out.put("subscriptionCount", Long.valueOf(subscriptionCount()));
        return out;
    }

    public long subscriptionCount() {
        try {
            return subscriptionRepository == null ? 0L : subscriptionRepository.count();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    /**
     * Rotate the DB pair. Existing subscriptions are bound to the old public
     * key and can never receive again, so they are deleted; devices re-enable.
     * Refuses when env keys are in use (rotate those in the server .env).
     */
    @Transactional
    public synchronized Map<String, Object> rotate() {
        if (envPairPresent() && validPair(properties.getVapidPublicKey(), properties.getVapidPrivateKey())) {
            throw new IllegalStateException(
                    "VAPID keys come from the server environment. Rotate WEB_PUSH_VAPID_* in the .env instead; "
                            + ROTATION_WARNING);
        }
        if (settingRepository == null || crypto == null || !crypto.canEncrypt()) {
            throw new IllegalStateException(
                    "Cannot rotate: MODEL_KEY_ENCRYPTION_KEY (or META_APP_SECRET) is needed to encrypt the new key.");
        }
        long removed = subscriptionCount();
        if (subscriptionRepository != null) {
            subscriptionRepository.deleteAll();
        }
        Keys generated = generate();
        PlatformSetting row = settingRepository.findById(PlatformSetting.ROW_ID)
                .orElseGet(PlatformSetting::new);
        row.setVapidPublicKey(generated.publicKey);
        row.setVapidPrivateKeyEnc(crypto.encrypt(generated.privateKey));
        row.setVapidCreatedAt(generated.createdAt);
        settingRepository.save(row);
        cached = new Keys(generated.publicKey, generated.privateKey, subject(), "db", generated.createdAt);
        log.warn("VAPID key rotated; {} push subscription(s) invalidated", removed);
        Map<String, Object> out = status();
        out.put("rotated", Boolean.TRUE);
        out.put("subscriptionsRemoved", Long.valueOf(removed));
        out.put("warning", ROTATION_WARNING);
        return out;
    }

    static List<String> envNames() {
        return Arrays.asList("WEB_PUSH_VAPID_PUBLIC_KEY", "WEB_PUSH_VAPID_PRIVATE_KEY", "WEB_PUSH_VAPID_SUBJECT");
    }
}
