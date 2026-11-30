package com.credi.shared.infrastructure.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Configures OpenAPI 3 documentation and Bearer JWT security metadata for Swagger UI.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Credi API",
                version = "1.0.0",
                description = "API REST de credito vecinal, cobranza y portal financiero (SI642)."),
        security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT")
public class OpenApiConfig {

    /**
     * Constructs the OpenAPI configuration class.
     */
    public OpenApiConfig() {
    }
}
