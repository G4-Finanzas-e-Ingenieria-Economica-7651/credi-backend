package com.credi.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ClockConfig} covering Lima system clock, fixed instants, and invalid configuration.
 */
class ClockConfigTest {

    private final ClockConfig config = new ClockConfig();

    /**
     * Positive-path tests verifying ISO-8601 instant and local datetime pinning in America/Lima.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies fixed ISO-8601 instant strings pin the application clock in America/Lima.
         */
        @Test
        void clockParsesFixedIsoInstant() {
            // Arrange
            String fixedIso = "2026-11-10T15:00:00Z";

            // Act
            Clock clock = config.clock(fixedIso);

            // Assert
            assertThat(clock.getZone()).isEqualTo(ZoneId.of("America/Lima"));
            assertThat(clock.instant()).isEqualTo(Instant.parse(fixedIso));
        }

        /**
         * Verifies fixed LocalDateTime strings are interpreted in America/Lima timezone.
         */
        @Test
        void clockParsesFixedLocalDateTimeInLimaZone() {
            // Arrange
            String fixedLocal = "2026-11-10T10:00:00";

            // Act
            Clock clock = config.clock(fixedLocal);

            // Assert
            assertThat(clock.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(clock.instant()).isEqualTo(Instant.parse("2026-11-10T15:00:00Z"));
        }
    }

    /**
     * Error-path tests verifying unparseable fixed-instant properties raise IllegalArgumentException.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies invalid timestamp strings are rejected cleanly on startup.
         */
        @Test
        void clockRejectsMalformedFixedInstant() {
            // Arrange
            String invalid = "not-a-timestamp";

            // Act
            Throwable thrown = catchThrowable(() -> config.clock(invalid));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid credi.clock.fixed-instant format");
        }
    }

    /**
     * Neutral-path tests verifying fallback to Lima system clock when fixed-instant is null or blank.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies blank and null fixed-instant settings produce a live Lima system clock.
         */
        @Test
        void clockFallsBackToSystemLimaClockWhenBlankOrNull() {
            // Arrange
            String blank = "   ";

            // Act
            Clock fromBlank = config.clock(blank);
            Clock fromNull = config.clock(null);

            // Assert
            assertThat(fromBlank.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(fromNull.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
        }
    }
}
