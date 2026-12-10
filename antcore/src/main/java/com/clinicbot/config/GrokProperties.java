package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from GROK_API_KEY / GROK_MODEL or grok.*.
 * Chat only. Embeddings stay on OpenAI.
 */
@Component
@ConfigurationProperties(prefix = "grok")
@Getter
@Setter
public class GrokProperties {
    private String apiKey;
    private String model = "grok-4";
    private int maxTokens = 1024;

}
