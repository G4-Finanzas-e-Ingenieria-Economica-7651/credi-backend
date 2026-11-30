package com.credi.shared.infrastructure.config;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the deterministic {@link Clock} bean shared across domain and audit components.
 *
 * <p>Defaults to {@code America/Lima} system time and can be pinned to a fixed instant
 * via property {@code credi.clock.fixed-instant} or environment variable
 * {@code CREDI_CLOCK_FIXED_INSTANT} for reproducible financial calculations.</p>
 */
@Configuration
public class ClockConfig {

    /** Canonical Peruvian commercial timezone used across all ledger timestamps. */
    public static final ZoneId LIMA_ZONE = ZoneId.of("America/Lima");

    /**
     * Constructs the Spring configuration for deterministic time injection.
     */
    public ClockConfig() {
    }

    /**
     * Creates the application-wide {@link Clock} anchored to {@code America/Lima}.
     *
     * @param fixedInstant optional ISO-8601 instant or local Lima timestamp to pin time
     * @return fixed clock when configured, or system clock in {@code America/Lima}
     * @throws IllegalArgumentException if {@code fixedInstant} is non-blank and unparseable
     */
    @Bean
    public Clock clock(@Value("${credi.clock.fixed-instant:}") String fixedInstant) {
        if (fixedInstant == null || fixedInstant.isBlank()) {
            return Clock.system(LIMA_ZONE);
        }
        Instant instant = parseInstant(fixedInstant.trim());
        return Clock.fixed(instant, LIMA_ZONE);
    }

    private Instant parseInstant(String raw) {
        try {
            return Instant.parse(raw);
        } catch (DateTimeParseException ignored) {
            try {
                LocalDateTime localDateTime = LocalDateTime.parse(raw);
                return localDateTime.atZone(LIMA_ZONE).toInstant();
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException(
                        "Invalid credi.clock.fixed-instant format: " + raw, ex);
            }
        }
    }
}
