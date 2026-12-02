package com.credi.shared.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
            Clock clock = config.clock(fixedIso, null);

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
            Clock clock = config.clock(fixedLocal, null);

            // Assert
            assertThat(clock.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(clock.instant()).isEqualTo(Instant.parse("2026-11-10T15:00:00Z"));
        }

        /**
         * Verifies a fixed date pins the Lima calendar date while keeping the real time of day.
         */
        @Test
        void clockPinsDateAndKeepsTimeOfDay() {
            // Arrange
            Clock base = Clock.fixed(Instant.parse("2026-12-02T20:30:15Z"), ClockConfig.LIMA_ZONE);
            Clock clock = new ClockConfig.FixedDateClock(LocalDate.parse("2026-12-03"), base);

            // Act
            LocalDateTime now = LocalDateTime.now(clock);

            // Assert
            assertThat(clock.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(now).isEqualTo(LocalDateTime.parse("2026-12-03T15:30:15"));
        }

        /**
         * Verifies the fixed-date property builds a Lima clock reporting that date.
         */
        @Test
        void clockUsesFixedDateWhenNoFixedInstant() {
            // Act
            Clock clock = config.clock("", "2026-12-03");

            // Assert
            assertThat(clock).isInstanceOf(ClockConfig.FixedDateClock.class);
            assertThat(clock.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(LocalDate.now(clock)).isEqualTo(LocalDate.parse("2026-12-03"));
        }

        /**
         * Verifies the fixed instant takes precedence over the fixed date.
         */
        @Test
        void fixedInstantWinsOverFixedDate() {
            // Act
            Clock clock = config.clock("2026-11-10T10:00:00", "2026-12-03");

            // Assert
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
            Throwable thrown = catchThrowable(() -> config.clock(invalid, null));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid credi.clock.fixed-instant format");
        }

        /**
         * Verifies an invalid fixed date is rejected cleanly on startup.
         */
        @Test
        void clockRejectsMalformedFixedDate() {
            // Act
            Throwable thrown = catchThrowable(() -> config.clock(null, "03/12/2026"));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid credi.clock.fixed-date format");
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
            Clock fromBlank = config.clock(blank, " ");
            Clock fromNull = config.clock(null, null);

            // Assert
            assertThat(fromBlank.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
            assertThat(fromNull.getZone()).isEqualTo(ClockConfig.LIMA_ZONE);
        }
    }
}
