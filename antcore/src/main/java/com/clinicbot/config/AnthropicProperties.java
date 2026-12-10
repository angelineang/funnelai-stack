package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from ANTHROPIC_API_KEY / ANTHROPIC_MODEL (relaxed binding) or anthropic.*.
 */
@Component
@ConfigurationProperties(prefix = "anthropic")
@Getter
@Setter
public class AnthropicProperties {
    private String apiKey;
    private String model = "claude-3-5-haiku-20241022";
    private int maxTokens = 1024;

}
