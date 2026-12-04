package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from GROK_API_KEY / GROK_MODEL or grok.*.
 * Chat only. Embeddings stay on OpenAI.
 */
@Component
@ConfigurationProperties(prefix = "grok")
public class GrokProperties {
    private String apiKey;
    private String model = "grok-4";
    private int maxTokens = 1024;

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public int getMaxTokens() { return maxTokens; }
    public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
}
