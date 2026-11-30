package com.credi.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import java.time.LocalDateTime;
import java.util.TimeZone;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * Unit tests for {@link JacksonConfig} verifying ISO-8601 temporal serialization and Lima timezone.
 */
class JacksonConfigTest {

    private final JacksonConfig config = new JacksonConfig();

    /**
     * Positive-path tests verifying ISO-8601 string serialization and America/Lima timezone setup.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link JacksonConfig#jacksonCustomizer()} disables numeric timestamps and sets Lima timezone.
         *
         * @throws Exception if JSON serialization fails
         */
        @Test
        void jacksonCustomizerSerializesDatesAsIsoStringsInLimaZone() throws Exception {
            // Arrange
            Jackson2ObjectMapperBuilderCustomizer customizer = config.jacksonCustomizer();
            Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
            LocalDateTime timestamp = LocalDateTime.of(2026, 11, 10, 10, 15, 30);

            // Act
            customizer.customize(builder);
            ObjectMapper mapper = builder.build();
            String json = mapper.writeValueAsString(timestamp);

            // Assert
            assertThat(mapper.isEnabled(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)).isFalse();
            assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)).isTrue();
            assertThat(mapper.getSerializationConfig().getTimeZone())
                    .isEqualTo(TimeZone.getTimeZone(ClockConfig.LIMA_ZONE));
            assertThat(json).isEqualTo("\"2026-11-10T10:15:30\"");
        }
    }

    /**
     * Error-path tests verifying null builder input and unknown JSON properties fail fast.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies passing null to the customizer fails fast and unknown properties are rejected.
         */
        @Test
        void jacksonCustomizerRejectsNullBuilderAndUnknownProperties() {
            // Arrange
            Jackson2ObjectMapperBuilderCustomizer customizer = config.jacksonCustomizer();
            Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
            customizer.customize(builder);
            ObjectMapper mapper = builder.build();

            // Act
            Throwable thrown = catchThrowable(() -> customizer.customize(null));
            Throwable unknownProp = catchThrowable(() -> mapper.readValue("{\"extra\":1}", SamplePayload.class));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
            assertThat(unknownProp).isInstanceOf(UnrecognizedPropertyException.class);
        }
    }

    private record SamplePayload(String name) {
    }

    /**
     * Neutral-path tests verifying configuration class instantiation.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies {@link JacksonConfig} instantiates cleanly.
         */
        @Test
        void jacksonConfigInstantiatesCleanly() {
            // Arrange
            JacksonConfig instance;

            // Act
            instance = new JacksonConfig();

            // Assert
            assertThat(instance.jacksonCustomizer()).isNotNull();
        }
    }
}
