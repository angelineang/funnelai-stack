package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from DEEPSEEK_API_KEY / DEEPSEEK_MODEL (relaxed binding) or deepseek.*.
 * Chat only. Embeddings stay on OpenAI.
 */
@Component
@ConfigurationProperties(prefix = "deepseek")
@Getter
@Setter
public class DeepSeekProperties {
    private String apiKey;
    private String model = "deepseek-chat";
    private int maxTokens = 1024;

}
