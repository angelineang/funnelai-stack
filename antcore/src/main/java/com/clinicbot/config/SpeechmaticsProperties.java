package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Speechmatics Melia 1 batch transcription (multilingual, code-switching).
 * Bound from SPEECHMATICS_API_KEY / SPEECHMATICS_ENABLED /
 * SPEECHMATICS_BASE_URL in the server (ECS) .env only — never in chat,
 * files or the portal. Disabled by default: OpenAI gpt-transcribe stays
 * the default until A/B evidence says otherwise. Training opt-in is an
 * account-level Speechmatics setting and must stay OFF (the discounted
 * rate is not taken); nothing in this code enables it.
 * No key or flag off = provider shows not-configured, never faked.
 */
@Component
@ConfigurationProperties(prefix = "speechmatics")
@Getter
@Setter
public class SpeechmaticsProperties {
    private String apiKey;
    private boolean enabled = false;
    private String baseUrl = "https://eu1.asr.api.speechmatics.com";
    private String model = "melia-1";
    /** Estimate only: Melia 1 list US$0.24/audio hour with training OFF. */
    private double costRmPerHour = 1.13d;
}
