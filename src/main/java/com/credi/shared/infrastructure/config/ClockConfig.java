package com.credi.shared.infrastructure.config;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the deterministic {@link Clock} bean shared across domain and audit components.
 *
 * <p>Defaults to {@code America/Lima} system time. It can be pinned to a fixed instant via
 * {@code credi.clock.fixed-instant} ({@code CREDI_CLOCK_FIXED_INSTANT}) for reproducible financial
 * calculations, or to a fixed calendar date with the real time of day via {@code credi.clock.fixed-date}
 * ({@code CREDI_CLOCK_FIXED_DATE}) for live demos anchored to a given day. The fixed instant wins when
 * both are set.</p>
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
     * @param fixedDate optional ISO-8601 date ({@code yyyy-MM-dd}) to pin the calendar date only
     * @return fixed clock, date-pinned clock, or system clock in {@code America/Lima}
     * @throws IllegalArgumentException if a non-blank value is unparseable
     */
    @Bean
    public Clock clock(
            @Value("${credi.clock.fixed-instant:}") String fixedInstant,
            @Value("${credi.clock.fixed-date:}") String fixedDate) {
        if (fixedInstant != null && !fixedInstant.isBlank()) {
            return Clock.fixed(parseInstant(fixedInstant.trim()), LIMA_ZONE);
        }
        if (fixedDate != null && !fixedDate.isBlank()) {
            return new FixedDateClock(parseDate(fixedDate.trim()), Clock.system(LIMA_ZONE));
        }
        return Clock.system(LIMA_ZONE);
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

    private LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid credi.clock.fixed-date format: " + raw, ex);
        }
    }

    /**
     * Clock that always reports a fixed calendar date in its zone while the time of day follows a base clock.
     *
     * <p>On the pinned date itself it matches the real clock exactly.</p>
     */
    public static final class FixedDateClock extends Clock {

        private final LocalDate date;
        private final Clock base;

        /**
         * Constructs a date-pinned clock.
         *
         * @param date calendar date to report
         * @param base clock supplying the zone and the time of day
         */
        public FixedDateClock(LocalDate date, Clock base) {
            this.date = Objects.requireNonNull(date, "Date must not be null.");
            this.base = Objects.requireNonNull(base, "Base clock must not be null.");
        }

        @Override
        public ZoneId getZone() {
            return base.getZone();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new FixedDateClock(date, base.withZone(zone));
        }

        @Override
        public Instant instant() {
            LocalTime timeOfDay = LocalTime.now(base);
            return date.atTime(timeOfDay).atZone(base.getZone()).toInstant();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof FixedDateClock that && date.equals(that.date) && base.equals(that.base);
        }

        @Override
        public int hashCode() {
            return Objects.hash(date, base);
        }

        @Override
        public String toString() {
            return "FixedDateClock[" + date + "," + base + "]";
        }
    }
}
