package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Meta Model API (Muse Spark / Muse Ember). Platform key from MODEL_API_KEY
 * in the server .env only — never stored in the database or returned by APIs.
 * One key serves both models; BYOK tenants save their own key per provider
 * through the encrypted company-key flow.
 */
@Component
@ConfigurationProperties(prefix = "meta-model")
@Getter
@Setter
public class MetaModelProperties {
    private String apiKey;
    private String sparkModel = "muse-spark-1.3";
    private String emberModel = "muse-ember-1.1";
    private int maxTokens = 1024;

    public boolean hasPlatformKey() {
        return apiKey != null && !apiKey.trim().isEmpty();
    }

    public String modelFor(String provider) {
        return "muse-ember".equals(provider) ? emberModel : sparkModel;
    }
}
