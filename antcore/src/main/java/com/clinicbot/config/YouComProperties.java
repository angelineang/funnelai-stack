package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * You.com Web Search API for GEO evidence only (not a chat provider).
 * Bound from YOU_COM_API_KEY / YOU_COM_BASE_URL / YOU_COM_COST_RM_PER_CALL
 * in the server (ECS) .env only — never in chat, files or the portal.
 * POST {baseUrl}/v1/search with X-API-Key header, country=MY.
 * No key = You.com GEO engine shows not-configured, never faked; the other
 * GEO engines (Perplexity/ChatGPT/Gemini) keep running as fallback.
 * Admin note: You.com free credits expire 60-90 days after signup, so claim
 * them only when ready to use them (you.com/platform).
 */
@Component
@ConfigurationProperties(prefix = "you-com")
@Getter
@Setter
public class YouComProperties {
    private String apiKey;
    private String baseUrl = "https://ydc-index.io";
    /** Estimate only: You.com list price US$5 per 1,000 search calls. */
    private double costRmPerCall = 0.022d;
}
