package com.clinicbot.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Publishes the antcore API catalog at {@code /swagger-ui.html} and {@code /v3/api-docs}.
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "portalBearer";

    @Bean
    public OpenAPI antcoreOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("FunnelAI antcore API")
                        .description("Portal, channel, engine, and admin HTTP APIs served by antcore.")
                        .version("0.1.0"))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .name(BEARER_SCHEME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("portal-token")
                                .description("Portal Authorization bearer token from /api/auth/login")));
    }
}
