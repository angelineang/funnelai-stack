package com.clinicbot.service;

import com.clinicbot.domain.CompanyModelKey;
import com.clinicbot.repository.CompanyModelKeyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Model account keys saved for one company.
 * A missing row means that company keeps using the platform key from the server environment.
 * The stored value is never logged and never returned in full.
 */
@Service
public class CompanyModelKeyService {

    /** Chat providers LlmChatService can call. Runway and Kling are not included. */
    public static final List<String> PROVIDERS = Arrays.asList(
            "openai", "claude", "gemini", "grok", "deepseek", "qwen", "llama");

    private static final int MAX_KEY_LENGTH = 2000;

    private final CompanyModelKeyRepository repository;

    public CompanyModelKeyService(CompanyModelKeyRepository repository) {
        this.repository = repository;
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

    @Transactional(readOnly = true)
    public String secret(Long tenantId, String provider) {
        if (repository == null || tenantId == null || !isProvider(provider)) {
            return "";
        }
        CompanyModelKey row = repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
        if (row == null || row.getApiKey() == null) {
            return "";
        }
        return row.getApiKey().trim();
    }

    @Transactional(readOnly = true)
    public boolean has(Long tenantId, String provider) {
        return !secret(tenantId, provider).isEmpty();
    }

    /** Providers this company has saved a key for. Empty means the company uses the platform models. */
    @Transactional(readOnly = true)
    public List<String> enabled(Long tenantId) {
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

    @Transactional(readOnly = true)
    public String masked(Long tenantId, String provider) {
        String stored = secret(tenantId, provider);
        if (stored.isEmpty()) {
            return "";
        }
        return mask(stored);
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
        CompanyModelKey row = repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
        if (row == null) {
            row = new CompanyModelKey();
            row.setTenantId(tenantId);
            row.setProvider(provider);
        }
        row.setApiKey(trimmed);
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
        CompanyModelKey row = repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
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
        if (tenantId == null || !isProvider(provider)) {
            return "";
        }
        CompanyModelKey row = repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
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
        CompanyModelKey row = repository.findByTenantIdAndProvider(tenantId, provider).orElse(null);
        if (row != null) {
            repository.delete(row);
        }
    }
}
