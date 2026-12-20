package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from MINERU_BASE_URL / MINERU_API_TOKEN. Empty values leave MinerU off.
 * The token is never stored in source.
 */
@Component
@ConfigurationProperties(prefix = "mineru")
@Getter
@Setter
public class MinerUProperties {
    private String baseUrl;
    private String apiToken;
}
