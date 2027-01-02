package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Runware image generation (Phase 1: Social Publisher + Manage ads).
 * Bound from RUNWARE_* in the server (ECS) .env only — never in chat,
 * files or the portal. Disabled by default and honest not-configured
 * until key + flag + an allowlisted model are all set. The allowlist
 * stays empty until a model's commercial licence + retention terms are
 * verified; only allowlisted models can ever be called.
 */
@Component
@ConfigurationProperties(prefix = "runware")
@Getter
@Setter
public class RunwareProperties {
    private String apiKey;
    private boolean enabled = false;
    private String baseUrl = "https://api.runware.ai/v1";
    /** Comma-separated AIR model ids verified for commercial use. */
    private String models = "";
    private String modelGenerate = "";
    private String modelRemoveBackground = "";
    private String modelUpscale = "";
    /** Per-company daily generation cap (quota guard). */
    private int dailyQuota = 50;
    /** Estimate only, shown to the owner before generating. */
    private double costRmPerImage = 0.30d;

    public List<String> allowlist() {
        List<String> out = new ArrayList<String>();
        if (models != null) {
            for (String m : models.split(",")) {
                String v = m.trim();
                if (!v.isEmpty()) out.add(v);
            }
        }
        return out;
    }

    public String modelFor(String operation) {
        String m = "removeBackground".equals(operation) ? modelRemoveBackground
                : "upscale".equals(operation) ? modelUpscale : modelGenerate;
        return m == null ? "" : m.trim();
    }

    public boolean configuredFor(String operation) {
        String model = modelFor(operation);
        return enabled && apiKey != null && !apiKey.trim().isEmpty()
                && !model.isEmpty() && allowlist().contains(model);
    }
}
