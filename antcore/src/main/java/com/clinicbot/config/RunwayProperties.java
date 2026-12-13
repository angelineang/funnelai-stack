package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Bound from RUNWAY_API_KEY (or RUNWAYML_API_SECRET) and runway.*.
 * Dev portal keys are prepaid credits on https://dev.runway.com — web-app credits do not apply.
 */
@Component
@ConfigurationProperties(prefix = "runway")
@Getter
@Setter
public class RunwayProperties {
    private String apiKey;
    private String baseUrl = "https://api.dev.runwayml.com";
    private String model = "gen4.5";
    private String ratio = "1280:720";
    private int duration = 5;
    private String version = "2024-11-06";
}
