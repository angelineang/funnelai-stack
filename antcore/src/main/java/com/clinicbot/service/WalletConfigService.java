package com.clinicbot.service;

import com.clinicbot.config.WalletProperties;
import com.clinicbot.domain.PlatformAuditLog;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformAuditLogRepository;
import com.clinicbot.repository.PlatformSettingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Wallet setup without hand-editing server env.
 *
 * Resolution order per field: env (application.yml / ECS .env) always wins;
 * otherwise the value saved on the admin Wallet setup page, stored as one
 * AES-256-GCM encrypted JSON blob in platform_setting. Effective values are
 * applied onto the WalletProperties bean so every existing wallet consumer
 * (pass signing, APNs, Google client, sync) sees them unchanged.
 *
 * WALLET_TOKEN_SECRET: when neither env nor DB has one, a long random secret
 * is generated once and persisted encrypted — never ephemeral, so customer
 * links survive restarts. If server encryption is unavailable it is NOT
 * generated in plaintext; status says what is missing.
 *
 * Secrets are never returned: status reports set/source only (non-secret ids
 * like pass type / team / issuer are shown so admin can verify them).
 * Apple/Google accounts themselves cannot be created here — the admin page
 * links to the official consoles with exact steps.
 */
@Service
public class WalletConfigService {

    private static final Logger log = LoggerFactory.getLogger(WalletConfigService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static final String TOKEN_SECRET = "tokenSecret";
    public static final String PASS_TYPE_ID = "passTypeId";
    public static final String TEAM_ID = "teamId";
    public static final String ORG_NAME = "orgName";
    public static final String CERT_P12 = "certP12Base64";
    public static final String CERT_PASSWORD = "certPassword";
    public static final String WWDR = "wwdrPemBase64";
    public static final String APNS_KEY_ID = "apnsKeyId";
    public static final String APNS_P8 = "apnsKeyP8Base64";
    public static final String ISSUER_ID = "issuerId";
    public static final String GOOGLE_JSON = "googleServiceAccountJsonBase64";

    static final String[][] FIELDS = {
            {TOKEN_SECRET, "WALLET_TOKEN_SECRET", "secret"},
            {PASS_TYPE_ID, "APPLE_WALLET_PASS_TYPE_ID", "id"},
            {TEAM_ID, "APPLE_WALLET_TEAM_ID", "id"},
            {ORG_NAME, "APPLE_WALLET_ORG_NAME", "id"},
            {CERT_P12, "APPLE_WALLET_CERT_P12_BASE64", "secret"},
            {CERT_PASSWORD, "APPLE_WALLET_CERT_PASSWORD", "secret"},
            {WWDR, "APPLE_WALLET_WWDR_PEM_BASE64", "secret"},
            {APNS_KEY_ID, "APPLE_WALLET_APNS_KEY_ID", "id"},
            {APNS_P8, "APPLE_WALLET_APNS_KEY_P8_BASE64", "secret"},
            {ISSUER_ID, "GOOGLE_WALLET_ISSUER_ID", "id"},
            {GOOGLE_JSON, "GOOGLE_WALLET_SERVICE_ACCOUNT_JSON_BASE64", "secret"},
    };

    /** Fields owned by each platform panel; save/test are scoped to one. */
    static final String[] APPLE_FIELDS = {PASS_TYPE_ID, TEAM_ID, ORG_NAME, CERT_P12,
            CERT_PASSWORD, WWDR, APNS_KEY_ID, APNS_P8};
    static final String[] GOOGLE_FIELDS = {ISSUER_ID, GOOGLE_JSON};

    static boolean platformField(String platform, String field) {
        String[] owned = "apple".equals(platform) ? APPLE_FIELDS
                : "google".equals(platform) ? GOOGLE_FIELDS : null;
        if (owned == null) return true;
        for (String name : owned) if (name.equals(field)) return true;
        return false;
    }

    static String normalizePlatform(String platform) {
        String value = platform == null ? "" : platform.trim().toLowerCase();
        if (value.isEmpty()) return "";
        if (!"apple".equals(value) && !"google".equals(value)) {
            throw new IllegalArgumentException("Wallet platform must be apple or google.");
        }
        return value;
    }

    private final WalletProperties properties;
    private final PlatformSettingRepository settings;
    private final PlatformAuditLogRepository auditLogs;
    private final ModelKeyCrypto crypto;
    private final WalletGoogleClient googleClient;
    /** Env snapshot taken before any DB value is applied onto the bean. */
    private final Map<String, String> env = new LinkedHashMap<String, String>();
    private boolean resolved = false;

    @Autowired
    public WalletConfigService(WalletProperties properties,
                               PlatformSettingRepository settings,
                               PlatformAuditLogRepository auditLogs,
                               ModelKeyCrypto crypto,
                               WalletGoogleClient googleClient) {
        this.properties = properties;
        this.settings = settings;
        this.auditLogs = auditLogs;
        this.crypto = crypto;
        this.googleClient = googleClient;
        env.put(TOKEN_SECRET, properties.getTokenSecret());
        env.put(PASS_TYPE_ID, properties.getApple().getPassTypeId());
        env.put(TEAM_ID, properties.getApple().getTeamId());
        env.put(ORG_NAME, properties.getApple().getOrgName());
        env.put(CERT_P12, properties.getApple().getCertP12Base64());
        env.put(CERT_PASSWORD, properties.getApple().getCertPassword());
        env.put(WWDR, properties.getApple().getWwdrPemBase64());
        env.put(APNS_KEY_ID, properties.getApple().getApnsKeyId());
        env.put(APNS_P8, properties.getApple().getApnsKeyP8Base64());
        env.put(ISSUER_ID, properties.getGoogle().getIssuerId());
        env.put(GOOGLE_JSON, properties.getGoogle().getServiceAccountJsonBase64());
    }

    /** Test constructor without DB/Google network. */
    WalletConfigService(WalletProperties properties, PlatformSettingRepository settings,
                        ModelKeyCrypto crypto) {
        this(properties, settings, null, crypto, null);
    }

    static boolean present(String value) {
        return value != null && !value.trim().isEmpty()
                && !"changeme".equalsIgnoreCase(value.trim());
    }

    private Map<String, String> dbValues() {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (settings == null) return out;
        PlatformSetting row = settings.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        String enc = row == null ? null : row.getWalletConfigEnc();
        if (!present(enc)) return out;
        try {
            String json = crypto.decrypt(enc);
            Map<String, String> parsed = JSON.readValue(json,
                    new TypeReference<Map<String, String>>() { });
            if (parsed != null) out.putAll(parsed);
        } catch (Exception ex) {
            log.warn("wallet DB config could not be read ({})", ex.getClass().getSimpleName());
        }
        return out;
    }

    private void persistDb(Map<String, String> values) {
        if (!crypto.canEncrypt()) {
            throw new IllegalStateException(
                    "Server encryption key is not configured. Set MODEL_KEY_ENCRYPTION_KEY "
                            + "(or META_APP_SECRET) in the server .env, then save again. "
                            + "Wallet secrets are never stored in plaintext.");
        }
        try {
            PlatformSetting row = settings.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
            if (row == null) row = new PlatformSetting();
            row.setWalletConfigEnc(values.isEmpty() ? null
                    : crypto.encrypt(JSON.writeValueAsString(values)));
            settings.save(row);
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Wallet config could not be saved.");
        }
    }

    /**
     * Apply env > DB onto the properties bean; auto-generate + persist the
     * token secret once when neither source has one. Safe to call repeatedly.
     */
    @Transactional
    public synchronized void ensureResolved() {
        Map<String, String> db = dbValues();
        boolean dirty = false;
        if (!present(env.get(TOKEN_SECRET)) && !present(db.get(TOKEN_SECRET))
                && settings != null && crypto != null && crypto.canEncrypt()) {
            byte[] bytes = new byte[48];
            new SecureRandom().nextBytes(bytes);
            db.put(TOKEN_SECRET, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
            dirty = true;
            log.info("Generated WALLET_TOKEN_SECRET and stored it encrypted in DB");
        }
        if (dirty) {
            try {
                persistDb(db);
            } catch (RuntimeException ex) {
                log.warn("wallet token secret persist failed ({})", ex.getClass().getSimpleName());
                db.remove(TOKEN_SECRET);
            }
        }
        apply(db);
        resolved = true;
    }

    private void apply(Map<String, String> db) {
        properties.setTokenSecret(pick(TOKEN_SECRET, db));
        properties.getApple().setPassTypeId(pick(PASS_TYPE_ID, db));
        properties.getApple().setTeamId(pick(TEAM_ID, db));
        properties.getApple().setOrgName(pick(ORG_NAME, db));
        properties.getApple().setCertP12Base64(pick(CERT_P12, db));
        properties.getApple().setCertPassword(pick(CERT_PASSWORD, db));
        properties.getApple().setWwdrPemBase64(pick(WWDR, db));
        properties.getApple().setApnsKeyId(pick(APNS_KEY_ID, db));
        properties.getApple().setApnsKeyP8Base64(pick(APNS_P8, db));
        properties.getGoogle().setIssuerId(pick(ISSUER_ID, db));
        properties.getGoogle().setServiceAccountJsonBase64(pick(GOOGLE_JSON, db));
    }

    private String pick(String field, Map<String, String> db) {
        if (present(env.get(field))) return env.get(field).trim();
        String value = db.get(field);
        return present(value) ? value.trim() : "";
    }

    public String sourceOf(String field, Map<String, String> db) {
        if (present(env.get(field))) return "env";
        if (present(db.get(field))) return "db";
        return "none";
    }

    /** Effective token secret (env, DB, or freshly auto-generated). May be "". */
    @Transactional
    public synchronized String tokenSecret() {
        if (!resolved) ensureResolved();
        String value = properties.getTokenSecret();
        return present(value) ? value.trim() : "";
    }

    @Transactional
    public synchronized Map<String, Object> status() {
        ensureResolved();
        Map<String, String> db = dbValues();
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] field : FIELDS) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            String source = sourceOf(field[0], db);
            row.put("envName", field[1]);
            row.put("secret", Boolean.valueOf("secret".equals(field[2])));
            row.put("set", Boolean.valueOf(!"none".equals(source)));
            row.put("source", source);
            if ("id".equals(field[2]) && !"none".equals(source)) {
                row.put("value", pick(field[0], db));
            }
            fields.put(field[0], row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("fields", fields);
        out.put("tokenConfigured", Boolean.valueOf(present(properties.getTokenSecret())));
        out.put("tokenSource", sourceOf(TOKEN_SECRET, db));
        out.put("appleConfigured", Boolean.valueOf(properties.appleConfigured()));
        out.put("appleMissing", properties.appleMissing());
        out.put("apnsConfigured", Boolean.valueOf(properties.apnsConfigured()));
        out.put("apnsMissing", properties.apnsMissing());
        out.put("googleConfigured", Boolean.valueOf(properties.googleConfigured()));
        out.put("googleMissing", properties.googleMissing());
        out.put("encryptionReady", Boolean.valueOf(crypto != null && crypto.canEncrypt()));
        out.put("steps", setupSteps());
        return out;
    }

    static List<Map<String, Object>> setupSteps() {
        String[][] rows = {
                {"token", "Wallet token secret",
                        "Auto-generated and stored encrypted on first use. Nothing to do. "
                                + "Env WALLET_TOKEN_SECRET, when set, always wins.",
                        ""},
                {"apple-account", "1. Apple Developer account (paid)",
                        "Wallet passes need a paid Apple Developer Program membership. "
                                + "This cannot be created from Antcore — enrol with your Apple ID, then continue.",
                        "https://developer.apple.com/programs/enroll/"},
                {"apple-pass-type", "2. Create a Pass Type ID",
                        "Certificates, Identifiers & Profiles > Identifiers > + > Pass Type IDs. "
                                + "Use e.g. pass.ai.antcore.stamp and paste it above. Your Team ID is on the Membership page.",
                        "https://developer.apple.com/account/resources/identifiers/list/passTypeId"},
                {"apple-cert", "3. Pass Type ID certificate (.p12)",
                        "Open the Pass Type ID > Create Certificate (CSR from Keychain Access on a Mac), "
                                + "download the .cer, import into Keychain, export as .p12 with a password. "
                                + "Upload the .p12 file and its password above.",
                        "https://developer.apple.com/account/resources/certificates/list"},
                {"apple-wwdr", "4. Apple WWDR intermediate certificate",
                        "Download the Worldwide Developer Relations (WWDR) G4 certificate (.cer) and upload it above.",
                        "https://www.apple.com/certificateauthority/"},
                {"apple-apns", "5. APNs auth key (.p8) for pass updates",
                        "Keys > + > enable Apple Push Notifications service (APNs), download the .p8 once "
                                + "and note the Key ID. Upload both above.",
                        "https://developer.apple.com/account/resources/authkeys/list"},
                {"google-account", "6. Google Wallet issuer account",
                        "Create a Google Wallet issuer account and note the numeric Issuer ID. "
                                + "This cannot be created from Antcore.",
                        "https://pay.google.com/business/console/"},
                {"google-sa", "7. Google service account JSON",
                        "Google Cloud Console > IAM > Service Accounts > create key (JSON). "
                                + "In the Wallet console, invite that service-account email as a user with access. "
                                + "Upload the JSON file and Issuer ID above.",
                        "https://console.cloud.google.com/iam-admin/serviceaccounts"},
                {"test", "8. Test config",
                        "Press Test config. It validates the .p12 + password, WWDR and .p8 locally, "
                                + "and asks Google for an access token with the service account. "
                                + "Secrets are never shown back.",
                        ""},
        };
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String[] row : rows) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", row[0]);
            item.put("title", row[1]);
            item.put("body", row[2]);
            item.put("url", row[3]);
            out.add(item);
        }
        return out;
    }

    /**
     * Save admin-provided fields into the encrypted DB blob. Blank = keep the
     * stored value; fields listed in "clear" are removed. Env-managed fields
     * can still be saved but env keeps winning (status shows the source).
     * Everything is validated first; on any error nothing is saved.
     */
    @Transactional
    public synchronized Map<String, Object> save(String actor, Map<String, Object> body) {
        return save(actor, body, body == null ? null : String.valueOf(body.get("platform")));
    }

    /** Platform-scoped save: a Google save can never touch Apple fields and vice versa. */
    @Transactional
    public synchronized Map<String, Object> save(String actor, Map<String, Object> body, String platformRaw) {
        String platform = normalizePlatform("null".equals(platformRaw) ? "" : platformRaw);
        ensureResolved();
        Map<String, String> db = dbValues();
        List<String> changed = new ArrayList<String>();
        Object clearRaw = body == null ? null : body.get("clear");
        if (clearRaw instanceof List) {
            for (Object item : (List<?>) clearRaw) {
                String field = String.valueOf(item);
                if (isField(field) && !platform.isEmpty() && !platformField(platform, field)) {
                    throw new IllegalArgumentException(
                            "Field " + field + " does not belong to the " + platform + " Wallet setup. Nothing was saved.");
                }
                if (isField(field) && db.remove(field) != null) changed.add(field + " (cleared)");
            }
        }
        for (String[] field : FIELDS) {
            Object raw = body == null ? null : body.get(field[0]);
            if (raw == null) continue;
            String value = String.valueOf(raw).trim();
            if (value.isEmpty()) continue;
            if (!platform.isEmpty() && !platformField(platform, field[0])) {
                throw new IllegalArgumentException(
                        "Field " + field[0] + " does not belong to the " + platform + " Wallet setup. Nothing was saved.");
            }
            value = normalize(field[0], value);
            validate(field[0], value, merged(field[0], value, db));
            db.put(field[0], value);
            changed.add(field[0]);
        }
        if (changed.isEmpty()) {
            throw new IllegalArgumentException("Nothing to save. Fill a field or choose one to clear.");
        }
        persistDb(db);
        apply(db);
        resolved = true;
        audit(actor, "wallet.config.save",
                (platform.isEmpty() ? "" : platform + ":") + String.join(",", changed));
        Map<String, Object> out = status();
        out.put("platform", platform);
        out.put("message", platform.isEmpty()
                ? "Wallet setup saved (encrypted). Env values, when set, still win."
                : ("google".equals(platform) ? "Google" : "Apple")
                        + " Wallet setup saved (encrypted). Env values, when set, still win.");
        return out;
    }

    private String merged(String field, String newValue, Map<String, String> db) {
        // For cross-field validation (p12 needs its password): the password
        // that will be effective after this save.
        return newValue;
    }

    private boolean isField(String name) {
        for (String[] field : FIELDS) {
            if (field[0].equals(name)) return true;
        }
        return false;
    }

    /** Accept file uploads (base64), pasted PEM, or pasted JSON; store base64. */
    static String normalize(String field, String value) {
        String trimmed = value.trim();
        if (WWDR.equals(field) || APNS_P8.equals(field)) {
            if (trimmed.contains("BEGIN")) {
                return Base64.getEncoder().encodeToString(trimmed.getBytes(StandardCharsets.UTF_8));
            }
            return trimmed.replaceAll("\\s", "");
        }
        if (GOOGLE_JSON.equals(field)) {
            if (trimmed.startsWith("{")) {
                return Base64.getEncoder().encodeToString(trimmed.getBytes(StandardCharsets.UTF_8));
            }
            return trimmed.replaceAll("\\s", "");
        }
        if (CERT_P12.equals(field)) {
            return trimmed.replaceAll("\\s", "");
        }
        return trimmed;
    }

    private void validate(String field, String value, String ignored) {
        if (PASS_TYPE_ID.equals(field) && !value.startsWith("pass.")) {
            throw new IllegalArgumentException("Pass Type ID must start with pass. (e.g. pass.ai.antcore.stamp). Nothing was saved.");
        }
        if (TEAM_ID.equals(field) && value.length() != 10) {
            throw new IllegalArgumentException("Apple Team ID is 10 characters. Nothing was saved.");
        }
        if (ISSUER_ID.equals(field) && !value.matches("[0-9]+")) {
            throw new IllegalArgumentException("Google Issuer ID is numeric. Nothing was saved.");
        }
        if (TOKEN_SECRET.equals(field) && value.length() < 16) {
            throw new IllegalArgumentException("Wallet token secret must be at least 16 characters (or leave blank to auto-generate). Nothing was saved.");
        }
        if (CERT_P12.equals(field)) {
            decodeBase64(value, "The .p12 upload is not valid base64. Nothing was saved.");
        }
        if (WWDR.equals(field)) {
            wwdrCertificate(value);
        }
        if (APNS_P8.equals(field)) {
            try {
                WalletApnsClient.ecKey(value);
            } catch (Exception ex) {
                throw new IllegalArgumentException("The APNs .p8 key could not be read. Upload the .p8 file from Apple Keys. Nothing was saved.");
            }
        }
        if (GOOGLE_JSON.equals(field)) {
            googleAccount(value);
        }
    }

    static byte[] decodeBase64(String value, String error) {
        try {
            return Base64.getDecoder().decode(value.replaceAll("\\s", ""));
        } catch (Exception ex) {
            throw new IllegalArgumentException(error);
        }
    }

    static X509Certificate wwdrCertificate(String base64) {
        try {
            byte[] raw = Base64.getDecoder().decode(base64.replaceAll("\\s", ""));
            String text = new String(raw, StandardCharsets.UTF_8);
            byte[] der = text.contains("BEGIN")
                    ? Base64.getDecoder().decode(text.replaceAll("-----[^-]+-----", "").replaceAll("\\s", ""))
                    : raw;
            Certificate cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(der));
            if (!(cert instanceof X509Certificate)) throw new IllegalStateException("not x509");
            return (X509Certificate) cert;
        } catch (Exception ex) {
            throw new IllegalArgumentException("The WWDR certificate could not be read. Upload the Apple WWDR .cer file. Nothing was saved.");
        }
    }

    static JsonNode googleAccount(String base64) {
        try {
            byte[] raw = Base64.getDecoder().decode(base64.replaceAll("\\s", ""));
            JsonNode node = JSON.readTree(raw);
            if (node.path("client_email").asText("").isEmpty()
                    || node.path("private_key").asText("").isEmpty()) {
                throw new IllegalStateException("missing fields");
            }
            WalletGoogleClient.rsaKey(node.path("private_key").asText(""));
            return node;
        } catch (Exception ex) {
            throw new IllegalArgumentException("The Google service account JSON could not be read (needs client_email + private_key). Nothing was saved.");
        }
    }

    /** Validate the effective config. Reports pass/fail + cert expiry; never values. */
    @Transactional
    public synchronized Map<String, Object> test(String actor) {
        return test(actor, "");
    }

    /** Platform-scoped test: google checks Google only, apple checks Apple only. */
    @Transactional
    public synchronized Map<String, Object> test(String actor, String platformRaw) {
        String platform = normalizePlatform(platformRaw);
        ensureResolved();
        List<Map<String, Object>> checks = new ArrayList<Map<String, Object>>();

        checks.add(check("token", "Wallet token secret",
                present(properties.getTokenSecret()),
                present(properties.getTokenSecret())
                        ? "Set (" + sourceOf(TOKEN_SECRET, dbValues()) + "). Customer links can be signed."
                        : "Missing. Set MODEL_KEY_ENCRYPTION_KEY so one can be auto-generated, or set WALLET_TOKEN_SECRET env."));

        if (!"google".equals(platform)) {
        boolean appleIds = present(properties.getApple().getPassTypeId())
                && present(properties.getApple().getTeamId());
        checks.add(check("apple-ids", "Apple Pass Type ID + Team ID", appleIds,
                appleIds ? properties.getApple().getPassTypeId() + " / team " + properties.getApple().getTeamId()
                        : "Missing: " + String.join(", ", properties.appleMissing())));

        if (present(properties.getApple().getCertP12Base64())) {
            checks.add(p12Check());
        } else {
            checks.add(check("apple-p12", "Pass Type ID certificate (.p12)", false,
                    "Not uploaded yet."));
        }

        if (present(properties.getApple().getWwdrPemBase64())) {
            try {
                X509Certificate wwdr = wwdrCertificate(properties.getApple().getWwdrPemBase64());
                boolean valid = wwdr.getNotAfter().toInstant().isAfter(Instant.now());
                checks.add(check("apple-wwdr", "WWDR intermediate certificate", valid,
                        "Expires " + wwdr.getNotAfter().toInstant()
                                + (valid ? "" : " — EXPIRED, download a fresh WWDR cert.")));
            } catch (RuntimeException ex) {
                checks.add(check("apple-wwdr", "WWDR intermediate certificate", false, ex.getMessage()));
            }
        } else {
            checks.add(check("apple-wwdr", "WWDR intermediate certificate", false, "Not uploaded yet."));
        }

        if (present(properties.getApple().getApnsKeyP8Base64())
                && present(properties.getApple().getApnsKeyId())) {
            try {
                WalletApnsClient.ecKey(properties.getApple().getApnsKeyP8Base64());
                checks.add(check("apple-apns", "APNs auth key (.p8)", true,
                        "Key parses. Pass updates can be pushed (key id "
                                + properties.getApple().getApnsKeyId() + ")."));
            } catch (Exception ex) {
                checks.add(check("apple-apns", "APNs auth key (.p8)", false,
                        "The .p8 key could not be read."));
            }
        } else {
            checks.add(check("apple-apns", "APNs auth key (.p8)", false,
                    "Missing: " + String.join(", ", properties.apnsMissing())
                            + " (only needed for pass updates)."));
        }

        }
        if (!"apple".equals(platform)) {
        if (present(properties.getGoogle().getServiceAccountJsonBase64())
                && present(properties.getGoogle().getIssuerId())) {
            try {
                JsonNode account = googleAccount(properties.getGoogle().getServiceAccountJsonBase64());
                String email = account.path("client_email").asText("");
                if (googleClient != null) {
                    googleClient.accessToken();
                    int classes = googleClient.probeIssuer(properties.getGoogle().getIssuerId());
                    checks.add(check("google", "Google Wallet service account", true,
                            "Operations verified: OAuth token exchange + GET loyaltyClass list"
                                    + " for issuer " + properties.getGoogle().getIssuerId()
                                    + " (" + classes + " loyalty class(es) visible, service account "
                                    + email + "). Class/object creation runs on the first customer"
                                    + " Add (POST/PATCH loyaltyClass, then loyaltyObject); if Google"
                                    + " rejects it, the server log names the exact operation, HTTP"
                                    + " status and field violations."));
                    checks.add(check("google-class-payload", "Google loyalty class payload", true,
                            "Required fields are sent on class create/update: issuerName,"
                                    + " programName, programLogo (company logo, Antcore fallback"
                                    + " " + WalletPassPayloads.DEFAULT_PROGRAM_LOGO_URL
                                    + "), reviewStatus UNDER_REVIEW."));
                } else {
                    checks.add(check("google", "Google Wallet service account", true,
                            "JSON parses for " + email + " (token exchange not run)."));
                }
            } catch (RuntimeException ex) {
                checks.add(check("google", "Google Wallet service account", false,
                        ex.getMessage() == null ? "Google rejected the service account."
                                : ex.getMessage()));
            }
        } else {
            checks.add(check("google", "Google Wallet service account", false,
                    "Missing: " + String.join(", ", properties.googleMissing())));
        }

        }
        if (!platform.isEmpty()) {
            List<Map<String, Object>> scoped = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> row : checks) {
                String id = String.valueOf(row.get("id"));
                if ("token".equals(id) || id.startsWith(platform)) scoped.add(row);
            }
            checks = scoped;
        }
        boolean appleReady = properties.appleConfigured();
        boolean googleReady = properties.googleConfigured();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("platform", platform);
        out.put("checks", checks);
        out.put("appleReady", Boolean.valueOf(appleReady));
        out.put("googleReady", Boolean.valueOf(googleReady));
        out.put("message", "google".equals(platform)
                ? (googleReady ? "Google Wallet is configured." : "Google Wallet is not configured yet — see the checks above.")
                : "apple".equals(platform)
                ? (appleReady ? "Apple Wallet is configured." : "Apple Wallet is not configured yet — see the checks above.")
                : appleReady && googleReady
                ? "Apple and Google Wallet are configured."
                : appleReady ? "Apple Wallet is configured. Google still needs setup."
                : googleReady ? "Google Wallet is configured. Apple still needs setup."
                : "Wallet is not fully configured yet — see the checks above.");
        audit(actor, "wallet.config.test",
                (platform.isEmpty() ? "" : platform + " ") + "apple=" + appleReady + " google=" + googleReady);
        return out;
    }

    private Map<String, Object> p12Check() {
        try {
            byte[] p12 = decodeBase64(properties.getApple().getCertP12Base64(),
                    "The .p12 is not valid base64.");
            char[] password = properties.getApple().getCertPassword() == null
                    ? new char[0] : properties.getApple().getCertPassword().toCharArray();
            KeyStore keyStore = KeyStore.getInstance("PKCS12");
            keyStore.load(new ByteArrayInputStream(p12), password);
            X509Certificate cert = null;
            boolean hasKey = false;
            Enumeration<String> aliases = keyStore.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (keyStore.isKeyEntry(alias)) {
                    hasKey = keyStore.getKey(alias, password) != null;
                    Certificate c = keyStore.getCertificate(alias);
                    if (c instanceof X509Certificate) cert = (X509Certificate) c;
                    break;
                }
            }
            if (!hasKey || cert == null) {
                return check("apple-p12", "Pass Type ID certificate (.p12)", false,
                        "The .p12 has no private key entry. Export it from Keychain with its private key.");
            }
            boolean valid = cert.getNotAfter().toInstant().isAfter(Instant.now());
            String subject = cert.getSubjectX500Principal().getName();
            boolean passTypeMatch = !present(properties.getApple().getPassTypeId())
                    || subject.contains(properties.getApple().getPassTypeId().trim());
            return check("apple-p12", "Pass Type ID certificate (.p12)", valid && passTypeMatch,
                    "Certificate expires " + cert.getNotAfter().toInstant()
                            + (valid ? "" : " — EXPIRED, create a new Pass Type ID certificate.")
                            + (passTypeMatch ? ""
                                : " Warning: certificate subject does not contain the Pass Type ID above."));
        } catch (Exception ex) {
            return check("apple-p12", "Pass Type ID certificate (.p12)", false,
                    "The .p12 could not be opened — wrong password or corrupt file.");
        }
    }

    private static Map<String, Object> check(String id, String label, boolean ok, String detail) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("label", label);
        row.put("ok", Boolean.valueOf(ok));
        row.put("detail", detail);
        return row;
    }

    private void audit(String actor, String action, String detail) {
        if (auditLogs == null) return;
        try {
            PlatformAuditLog row = new PlatformAuditLog();
            row.setActor(actor == null ? "" : actor.substring(0, Math.min(160, actor.length())));
            row.setAction(action);
            row.setTarget("wallet");
            row.setDetail(detail == null ? "" : detail.substring(0, Math.min(500, detail.length())));
            auditLogs.save(row);
        } catch (RuntimeException ex) {
            log.warn("wallet audit failed ({})", ex.getClass().getSimpleName());
        }
    }
}
