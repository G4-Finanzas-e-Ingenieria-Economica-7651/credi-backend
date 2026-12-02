package com.credi.demo.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.exception.DomainException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DemoAccessGuard} covering enablement, key checks and throttling.
 */
class DemoAccessGuardTest {

    private static final String KEY = "clave-demo-segura-2026";
    private static final String IP = "203.0.113.10";
    private static final String OTHER_IP = "198.51.100.7";

    /**
     * Positive-path tests.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies the exact key (with surrounding spaces) is accepted.
         */
        @Test
        void acceptsConfiguredKey() {
            // Arrange
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, new MutableClock(Instant.EPOCH));

            // Act
            Throwable thrown = catchThrowable(() -> guard.verify("  " + KEY + " ", IP));

            // Assert
            assertThat(guard.isEnabled()).isTrue();
            assertThat(thrown).isNull();
        }

        /**
         * Verifies throttling expires after the failure window on the wall clock.
         */
        @Test
        void allowsAttemptsAgainAfterFailureWindow() {
            // Arrange
            MutableClock clock = new MutableClock(Instant.parse("2026-12-02T10:00:00Z"));
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, clock);
            for (int i = 0; i < DemoAccessGuard.MAX_FAILURES_PER_WINDOW; i++) {
                catchThrowable(() -> guard.verify("incorrecta", IP));
            }

            // Act
            clock.advance(DemoAccessGuard.FAILURE_WINDOW.plusSeconds(1));
            Throwable thrown = catchThrowable(() -> guard.verify(KEY, IP));

            // Assert
            assertThat(thrown).isNull();
        }

        /**
         * Verifies a client sending wrong keys does not lock out the presenter on another IP.
         */
        @Test
        void throttlingIsPerClient() {
            // Arrange
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, new MutableClock(Instant.EPOCH));
            for (int i = 0; i < DemoAccessGuard.MAX_FAILURES_PER_WINDOW; i++) {
                catchThrowable(() -> guard.verify("incorrecta", OTHER_IP));
            }

            // Act
            Throwable presenter = catchThrowable(() -> guard.verify(KEY, IP));
            Throwable attacker = catchThrowable(() -> guard.verify(KEY, OTHER_IP));

            // Assert
            assertThat(presenter).isNull();
            assertThat(attacker).isInstanceOf(TooManyRequestsException.class);
        }
    }

    /**
     * Error-path tests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies the feature answers DEMO_DISABLED when off or when the key is too short.
         */
        @Test
        void rejectsWhenDisabledOrKeyTooShort() {
            // Arrange
            DemoAccessGuard off = new DemoAccessGuard(false, KEY, false, new MutableClock(Instant.EPOCH));
            DemoAccessGuard shortKey = new DemoAccessGuard(true, "corta", false, new MutableClock(Instant.EPOCH));

            // Act
            Throwable offThrown = catchThrowable(() -> off.verify(KEY, IP));
            Throwable shortThrown = catchThrowable(() -> shortKey.verify("corta", IP));

            // Assert
            assertThat(offThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(((DomainException) offThrown).getErrorCode()).isEqualTo("DEMO_DISABLED");
            assertThat(shortKey.isEnabled()).isFalse();
            assertThat(shortThrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies wrong or missing keys are rejected with DEMO_KEY_INVALID.
         */
        @Test
        void rejectsWrongOrMissingKey() {
            // Arrange
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, new MutableClock(Instant.EPOCH));

            // Act
            Throwable wrong = catchThrowable(() -> guard.verify("otra-clave-cualquiera", IP));
            Throwable missing = catchThrowable(() -> guard.verify(null, IP));

            // Assert
            assertThat(wrong).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(((DomainException) wrong).getErrorCode()).isEqualTo("DEMO_KEY_INVALID");
            assertThat(missing).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies repeated invalid keys from one client are throttled, even for the right key.
         */
        @Test
        void throttlesAfterTooManyFailures() {
            // Arrange
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, new MutableClock(Instant.EPOCH));
            for (int i = 0; i < DemoAccessGuard.MAX_FAILURES_PER_WINDOW; i++) {
                catchThrowable(() -> guard.verify("incorrecta", IP));
            }

            // Act
            Throwable thrown = catchThrowable(() -> guard.verify(KEY, IP));

            // Assert
            assertThat(thrown).isInstanceOf(TooManyRequestsException.class);
            assertThat(((DomainException) thrown).getErrorCode()).isEqualTo("DEMO_KEY_THROTTLED");
        }

        /**
         * Verifies the full export stays disabled unless explicitly enabled.
         */
        @Test
        void rejectsSnapshotUnlessEnabled() {
            // Arrange
            DemoAccessGuard guard = new DemoAccessGuard(true, KEY, false, new MutableClock(Instant.EPOCH));
            DemoAccessGuard allowed = new DemoAccessGuard(true, KEY, true, new MutableClock(Instant.EPOCH));

            // Act
            Throwable thrown = catchThrowable(() -> guard.verifySnapshot(KEY, IP));
            Throwable allowedThrown = catchThrowable(() -> allowed.verifySnapshot(KEY, IP));

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(((DomainException) thrown).getErrorCode()).isEqualTo("DEMO_SNAPSHOT_DISABLED");
            assertThat(allowedThrown).isNull();
        }
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
