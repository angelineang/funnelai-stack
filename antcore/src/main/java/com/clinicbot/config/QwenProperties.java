package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from QWEN_API_KEY / QWEN_MODEL / QWEN_BASE_URL / QWEN_MAX_TOKENS or qwen.*.
 * Chat only. Embeddings stay on OpenAI.
 * baseUrl is the full chat-completions URL. International DashScope is the default
 * (Malaysia). China DashScope is selected by setting QWEN_BASE_URL.
 */
@Component
@ConfigurationProperties(prefix = "qwen")
public class QwenProperties {
    private String apiKey;
    private String model = "qwen-plus";
    private int maxTokens = 1024;
    private String baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions";

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public int getMaxTokens() { return maxTokens; }
    public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
}
