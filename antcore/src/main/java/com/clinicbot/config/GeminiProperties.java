package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from GEMINI_API_KEY / GEMINI_MODEL (relaxed binding) or gemini.*.
 * gemini-2.0-flash was shut down on 2026-06-01. Default is the current Flash model.
 */
@Component
@ConfigurationProperties(prefix = "gemini")
@Getter
@Setter
public class GeminiProperties {
    private String apiKey;
    private String model = "gemini-3.8-flash";
    private int maxTokens = 1024;
    /** Image studio uses the same GEMINI_API_KEY; no separate provider/key. */
    private String imageModel = "gemini-2.5-flash-image";
    private boolean imageEnabled = true;
    private int imageDailyQuota = 50;
    /** Estimate only (~US$0.039/image), shown before generating. */
    private double imageCostRmPerImage = 0.18d;

    public boolean imageConfigured() {
        return imageEnabled && apiKey != null && !apiKey.trim().isEmpty()
                && imageModel != null && !imageModel.trim().isEmpty();
    }

}
