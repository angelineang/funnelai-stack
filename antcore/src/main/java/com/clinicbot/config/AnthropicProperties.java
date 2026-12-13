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
    /** Prefer alias; claude-3-5-haiku-20241022 retired Feb 2026 → Anthropic HTTP 404. */
    private String model = "claude-haiku-4-5";
    private int maxTokens = 1024;

}
