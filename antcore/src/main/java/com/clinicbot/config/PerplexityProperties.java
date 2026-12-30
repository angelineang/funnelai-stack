package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Perplexity API for GEO auto checks only (not a chat provider).
 * Bound from PERPLEXITY_API_KEY / PERPLEXITY_MODEL / PERPLEXITY_BASE_URL
 * or perplexity.*. Sonar chat completions ended 2026-09-27; checks call
 * the Agent API (POST {baseUrl}/v1/agent), legacy sonar model names map
 * to an effort level.
 * No key = Perplexity GEO engine shows not-configured, never faked.
 */
@Component
@ConfigurationProperties(prefix = "perplexity")
@Getter
@Setter
public class PerplexityProperties {
    private String apiKey;
    private String model = "sonar";
    private String baseUrl = "https://api.perplexity.ai";
}
