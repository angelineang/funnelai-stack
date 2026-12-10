package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from LLAMA_API_KEY / LLAMA_MODEL / LLAMA_BASE_URL (relaxed binding) or llama.*.
 * Chat only. Embeddings stay on OpenAI.
 * baseUrl is the full chat-completions URL because OpenRouter, Groq, and Together differ.
 */
@Component
@ConfigurationProperties(prefix = "llama")
@Getter
@Setter
public class LlamaProperties {
    private String apiKey;
    private String model = "meta-llama/llama-3.3-70b-instruct";
    private String baseUrl = "https://openrouter.ai/api/v1/chat/completions";
    private int maxTokens = 1024;

}
