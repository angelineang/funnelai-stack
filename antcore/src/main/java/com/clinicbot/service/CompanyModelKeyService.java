package com.clinicbot.service;

import com.clinicbot.domain.AiEngineAuditLog;
import com.clinicbot.domain.CompanyModelKey;
import com.clinicbot.repository.AiEngineAuditLogRepository;
import com.clinicbot.repository.CompanyModelKeyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Model account keys saved for one company (BYOK).
 * Keys are AES-256-GCM encrypted at rest (ModelKeyCrypto), never logged and
 * never returned in full; the UI only sees the last 4 characters.
 * Whether saved keys are USED is decided by Tenant.llmMode, not key presence:
 * in Smart Routing (PLATFORM) saved keys stay encrypted and inactive.
 */
@Service
public class CompanyModelKeyService {

    private static final Logger log = LoggerFactory.getLogger(CompanyModelKeyService.class);

    /** Chat providers LlmChatService can call. Runway and Kling are not included. */
    public static final List<String> PROVIDERS = Arrays.asList(
            "openai", "claude", "gemini", "grok", "deepseek", "qwen", "llama", "muse-spark", "muse-ember");

    public static final String STATUS_VALID = "VALID";
    public static final String STATUS_INVALID = "INVALID";
    public static final String STATUS_QUOTA = "QUOTA";
    public static final String STATUS_UNTESTED = "UNTESTED";

    private static final int MAX_KEY_LENGTH = 2000;

    private final CompanyModelKeyRepository repository;
    private final ModelKeyCrypto crypto;
    private AiEngineAuditLogRepository auditRepository;

    @Autowired
    public CompanyModelKeyService(CompanyModelKeyRepository repository, ModelKeyCrypto crypto) {
        this.repository = repository;
        this.crypto = crypto;
    }

    @Autowired(required = false)
    public void setAuditRepository(AiEngineAuditLogRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    public static boolean isProvider(String provider) {
        return provider != null && PROVIDERS.contains(provider);
    }

    /** Last four characters, or bullets when that would reveal the whole key. */
    public static String mask(String apiKey) {
        if (apiKey == null) {
            return "";
        }
        String trimmed = apiKey.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() <= 4) {
            return "••••";
        }
        return "••••" + trimmed.substring(trimmed.length() - 4);
    }

    private CompanyModelKey row(Long tenantId, String provider) {
        if (repository == null || tenantId == null || !isProvider(provider)) {
            return null;
        }
        return repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
    }

    /** Decrypted key for a provider call. Empty when none saved. Never log the result. */
    @Transactional(readOnly = true)
    public String secret(Long tenantId, String provider) {
        CompanyModelKey row = row(tenantId, provider);
        if (row == null || row.getApiKey() == null) {
            return "";
        }
        return crypto.decrypt(row.getApiKey()).trim();
    }

    @Transactional(readOnly = true)
    public boolean has(Long tenantId, String provider) {
        CompanyModelKey row = row(tenantId, provider);
        return row != null && row.getApiKey() != null && !row.getApiKey().trim().isEmpty();
    }

    /**
     * Providers usable in the BYOK pool: saved key and not marked INVALID.
     * UNTESTED/VALID/QUOTA keys are tried (quota may recover); INVALID is excluded.
     */
    @Transactional(readOnly = true)
    public List<String> enabled(Long tenantId) {
        List<String> out = new ArrayList<String>();
        if (tenantId == null) {
            return out;
        }
        for (String provider : PROVIDERS) {
            CompanyModelKey row = row(tenantId, provider);
            if (row != null && has(tenantId, provider)
                    && !STATUS_INVALID.equals(statusOf(row))) {
                out.add(provider);
            }
        }
        return out;
    }

    /** All providers with a saved key, whatever the status. */
    @Transactional(readOnly = true)
    public List<String> savedProviders(Long tenantId) {
        List<String> out = new ArrayList<String>();
        if (tenantId == null) {
            return out;
        }
        for (String provider : PROVIDERS) {
            if (has(tenantId, provider)) {
                out.add(provider);
            }
        }
        return out;
    }

    public static String statusOf(CompanyModelKey row) {
        if (row == null || row.getKeyStatus() == null || row.getKeyStatus().trim().isEmpty()) {
            return STATUS_UNTESTED;
        }
        return row.getKeyStatus().trim().toUpperCase();
    }

    @Transactional(readOnly = true)
    public String masked(Long tenantId, String provider) {
        CompanyModelKey row = row(tenantId, provider);
        if (row == null || row.getApiKey() == null || row.getApiKey().trim().isEmpty()) {
            return "";
        }
        if (row.getKeyLast4() != null && !row.getKeyLast4().trim().isEmpty()) {
            return "••••" + row.getKeyLast4().trim();
        }
        return mask(crypto.decrypt(row.getApiKey()));
    }

    /** Per-provider key info for the Engine Hub (mask/status only, no key material). */
    @Transactional(readOnly = true)
    public Map<String, Map<String, Object>> keyInfo(Long tenantId) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<String, Map<String, Object>>();
        if (tenantId == null) {
            return out;
        }
        for (String provider : PROVIDERS) {
            CompanyModelKey row = row(tenantId, provider);
            if (row == null || row.getApiKey() == null || row.getApiKey().trim().isEmpty()) {
                continue;
            }
            Map<String, Object> info = new LinkedHashMap<String, Object>();
            info.put("masked", masked(tenantId, provider));
            info.put("status", statusOf(row));
            info.put("lastTestedAt", row.getKeyLastTestedAt() == null ? "" : row.getKeyLastTestedAt().toString());
            info.put("lastError", row.getKeyLastError() == null ? "" : row.getKeyLastError());
            out.put(provider, info);
        }
        return out;
    }

    @Transactional
    public void save(Long tenantId, String provider, String apiKey) {
        if (tenantId == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        if (!isProvider(provider)) {
            throw new IllegalArgumentException("That model does not take a company key.");
        }
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter an API key.");
        }
        String trimmed = apiKey.trim();
        if (trimmed.indexOf('•') >= 0 || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Enter the full API key.");
        }
        if (trimmed.length() < 8) {
            throw new IllegalArgumentException("That API key is too short.");
        }
        if (trimmed.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("That API key is too long.");
        }
        CompanyModelKey row = row(tenantId, provider);
        if (row == null) {
            row = new CompanyModelKey();
            row.setTenantId(tenantId);
            row.setProvider(provider);
        }
        row.setApiKey(crypto.encrypt(trimmed));
        row.setKeyLast4(trimmed.substring(trimmed.length() - 4));
        row.setKeyStatus(STATUS_UNTESTED);
        row.setKeyLastTestedAt(null);
        row.setKeyLastError(null);
        repository.save(row);
    }

    /** Saves or clears the optional model id on an existing company key row. */
    @Transactional
    public void saveModel(Long tenantId, String provider, String model) {
        if (tenantId == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        if (!isProvider(provider)) {
            throw new IllegalArgumentException("That model does not take a company key.");
        }
        CompanyModelKey row = row(tenantId, provider);
        if (row == null) {
            throw new IllegalArgumentException("Save an API key for this provider before setting its model.");
        }
        String cleaned = model == null ? "" : model.trim();
        if (cleaned.isEmpty()) {
            row.setModel(null);
        } else {
            row.setModel(LlmModelConfigService.sanitizeModel(cleaned));
        }
        repository.save(row);
    }

    @Transactional(readOnly = true)
    public String model(Long tenantId, String provider) {
        CompanyModelKey row = row(tenantId, provider);
        if (row == null || row.getModel() == null) {
            return "";
        }
        return row.getModel().trim();
    }

    @Transactional
    public void clear(Long tenantId, String provider) {
        if (tenantId == null || !isProvider(provider)) {
            throw new IllegalArgumentException("That model does not take a company key.");
        }
        CompanyModelKey row = row(tenantId, provider);
        if (row != null) {
            repository.delete(row);
        }
    }

    /** Records a key test outcome. Error text must already be sanitised. */
    @Transactional
    public void recordTest(Long tenantId, String provider, String status, String sanitisedError) {
        CompanyModelKey row = row(tenantId, provider);
        if (row == null) {
            return;
        }
        row.setKeyStatus(status);
        row.setKeyLastTestedAt(Instant.now());
        row.setKeyLastError(sanitisedError == null || sanitisedError.trim().isEmpty()
                ? null : clip(sanitisedError.trim(), 255));
        repository.save(row);
    }

    /**
     * A live BYOK call failed. Auth/quota failures update the status chip so the
     * owner sees it in AI Engine Hub; other failures only refresh lastError.
     */
    @Transactional
    public void recordRuntimeFailure(Long tenantId, String provider, String sanitisedError) {
        CompanyModelKey row = row(tenantId, provider);
        if (row == null) {
            return;
        }
        String classified = classifyError(sanitisedError);
        if (classified != null) {
            row.setKeyStatus(classified);
            row.setKeyLastTestedAt(Instant.now());
        }
        row.setKeyLastError(sanitisedError == null ? null : clip(sanitisedError.trim(), 255));
        repository.save(row);
        log.warn("BYOK key failure tenant={} provider={} status={} error={}",
                tenantId, provider, statusOf(row), row.getKeyLastError());
    }

    /** VALID/INVALID/QUOTA from a sanitised provider error, or null when unclear. */
    public static String classifyError(String error) {
        if (error == null) {
            return null;
        }
        String e = error.toLowerCase();
        if (e.contains("http 401") || e.contains("http 403")
                || e.contains("invalid api key") || e.contains("incorrect api key")
                || e.contains("unauthorized") || e.contains("authentication")) {
            return STATUS_INVALID;
        }
        if (e.contains("http 429") || e.contains("http 402")
                || e.contains("quota") || e.contains("insufficient")
                || e.contains("rate limit") || e.contains("billing")) {
            return STATUS_QUOTA;
        }
        return null;
    }

    /** Strips anything that could carry key material out of a provider error. */
    public static String sanitiseError(String error, String provider) {
        if (error == null || error.trim().isEmpty()) {
            return "The provider did not answer.";
        }
        String e = error.trim();
        // Provider errors from our clients are "X chat failed: HTTP nnn." style;
        // anything long or key-shaped is replaced, never echoed.
        if (e.length() > 160 || e.contains("sk-") || e.contains("Bearer")) {
            String classified = classifyError(e);
            if (STATUS_INVALID.equals(classified)) {
                return provider + " rejected the key (invalid or no access).";
            }
            if (STATUS_QUOTA.equals(classified)) {
                return provider + " quota or rate limit reached.";
            }
            return "The provider did not answer.";
        }
        return e;
    }

    /**
     * Encrypts legacy plaintext rows in place (and re-encrypts v0 rows once the
     * dedicated env key exists), filling key_last4. Returns rows migrated.
     */
    @Transactional
    public int migratePlaintextKeys() {
        if (repository == null || !crypto.canEncrypt()) {
            if (repository != null && !repository.findAll().isEmpty()) {
                log.warn("Company model keys exist but no encryption secret is configured; "
                        + "set MODEL_KEY_ENCRYPTION_KEY in the server .env.");
            }
            return 0;
        }
        int migrated = 0;
        for (CompanyModelKey row : repository.findAll()) {
            String stored = row.getApiKey();
            if (stored == null || stored.trim().isEmpty()) {
                continue;
            }
            boolean changed = false;
            if (crypto.needsMigration(stored)) {
                String plain = crypto.decrypt(stored);
                row.setApiKey(crypto.encrypt(plain));
                if (row.getKeyLast4() == null && plain.length() >= 4) {
                    row.setKeyLast4(plain.substring(plain.length() - 4));
                }
                changed = true;
                migrated++;
            } else if (row.getKeyLast4() == null) {
                String plain = crypto.decrypt(stored);
                if (plain.length() >= 4) {
                    row.setKeyLast4(plain.substring(plain.length() - 4));
                    changed = true;
                }
            }
            if (changed) {
                repository.save(row);
            }
        }
        if (migrated > 0) {
            log.info("Encrypted {} company model key row(s) at rest.", migrated);
        }
        return migrated;
    }

    /** Audit entry with no key material. Best-effort: never blocks the action. */
    public void audit(Long tenantId, String actor, String action, String provider, String mode, String detail) {
        if (auditRepository == null || tenantId == null) {
            return;
        }
        try {
            AiEngineAuditLog entry = new AiEngineAuditLog();
            entry.setTenantId(tenantId);
            entry.setActor(actor == null || actor.trim().isEmpty() ? "unknown" : clip(actor.trim(), 160));
            entry.setAction(action);
            entry.setProvider(provider);
            entry.setMode(mode);
            entry.setDetail(detail == null ? null : clip(detail, 255));
            auditRepository.save(entry);
        } catch (RuntimeException ex) {
            log.warn("AI engine audit write failed: {}", ex.getClass().getSimpleName());
        }
    }

    private static String clip(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
