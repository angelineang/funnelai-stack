package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Perplexity API for GEO auto checks only (not a chat provider).
 * Bound from PERPLEXITY_API_KEY / PERPLEXITY_MODEL or perplexity.*.
 * No key = Perplexity GEO engine shows not-configured, never faked.
 */
@Component
@ConfigurationProperties(prefix = "perplexity")
@Getter
@Setter
public class PerplexityProperties {
    private String apiKey;
    private String model = "sonar";
}
