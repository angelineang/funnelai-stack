package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from LLAMA_API_KEY / LLAMA_MODEL / LLAMA_BASE_URL (relaxed binding) or llama.*.
 * Chat only. Embeddings stay on OpenAI.
 * baseUrl is the full chat-completions URL because OpenRouter, Groq, and Together differ.
 */
@Component
@ConfigurationProperties(prefix = "llama")
public class LlamaProperties {
    private String apiKey;
    private String model = "meta-llama/llama-3.3-70b-instruct";
    private String baseUrl = "https://openrouter.ai/api/v1/chat/completions";
    private int maxTokens = 1024;

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public int getMaxTokens() { return maxTokens; }
    public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
}
