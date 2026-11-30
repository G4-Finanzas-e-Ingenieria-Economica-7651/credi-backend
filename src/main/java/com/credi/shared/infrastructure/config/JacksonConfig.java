package com.credi.shared.infrastructure.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.util.TimeZone;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures Jackson JSON serialization consistently with ISO-8601 dates and Lima timezone.
 */
@Configuration
public class JacksonConfig {

    /**
     * Constructs the Spring configuration for JSON object mapping.
     */
    public JacksonConfig() {
    }

    /**
     * Customizes Jackson to serialize temporal values as ISO-8601 strings in {@code America/Lima}.
     *
     * @return builder customizer applied to Spring Boot's primary {@code ObjectMapper}
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jacksonCustomizer() {
        return builder -> builder
                .modules(new JavaTimeModule())
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .featuresToEnable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .timeZone(TimeZone.getTimeZone(ClockConfig.LIMA_ZONE));
    }
}
