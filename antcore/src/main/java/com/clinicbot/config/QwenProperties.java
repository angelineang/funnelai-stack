package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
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
@Getter
@Setter
public class QwenProperties {
    private String apiKey;
    private String model = "qwen-plus";
    private int maxTokens = 1024;
    private String baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions";

}
