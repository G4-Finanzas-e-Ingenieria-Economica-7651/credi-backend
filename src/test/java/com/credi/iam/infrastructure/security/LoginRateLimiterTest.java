package com.credi.iam.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for {@link LoginRateLimiter} covering identifier lockout, IP spray lockout,
 * Retry-After computation, lockout expiry, success reset, and public lookup rate limiting.
 */
class LoginRateLimiterTest {

    private static MutableClock mutableClock(Instant initial) {
        return new MutableClock(initial);
    }

    /**
     * Positive-path tests verifying allowed attempts, reset on success, and lockout expiration.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies successful login clears consecutive failures and expired lockouts allow retries.
         */
        @Test
        void clearsFailuresOnSuccessAndUnlocksAfterLockoutDuration() {
            // Arrange
            MutableClock clock = mutableClock(Instant.parse("2026-11-10T10:00:00Z"));
            LoginRateLimiter limiter = new LoginRateLimiter(clock, 5, 15);

            // Act
            for (int i = 0; i < 4; i++) {
                limiter.recordLoginFailure("user@credi.pe", "10.0.0.1");
            }
            limiter.recordLoginSuccess("user@credi.pe", "10.0.0.1");
            limiter.checkLoginAllowed("user@credi.pe", "10.0.0.1");

            for (int i = 0; i < 5; i++) {
                limiter.recordLoginFailure("temp-lock@credi.pe", "10.0.0.2");
            }
            clock.advance(Duration.ofMinutes(16));
            limiter.checkLoginAllowed("temp-lock@credi.pe", "10.0.0.2");

            // Assert
            assertThat(limiter).isNotNull();
        }

        /**
         * Verifies reset clears active lockouts even when the business clock is frozen.
         */
        @Test
        void resetClearsActiveLockoutsUnderFrozenClock() {
            // Arrange
            MutableClock clock = mutableClock(Instant.parse("2026-11-10T15:00:00Z"));
            LoginRateLimiter limiter = new LoginRateLimiter(clock, 5, 15);
            for (int i = 0; i < 5; i++) {
                limiter.recordLoginFailure("admin@donjose.pe", "10.0.0.9");
            }
            Throwable lockedBefore = catchThrowable(() -> limiter.checkLoginAllowed("admin@donjose.pe", "10.0.0.9"));

            // Act
            limiter.reset();
            Throwable afterReset = catchThrowable(() -> limiter.checkLoginAllowed("admin@donjose.pe", "10.0.0.9"));

            // Assert
            assertThat(lockedBefore).isInstanceOf(TooManyRequestsException.class);
            assertThat(afterReset).isNull();
        }
    }

    /**
     * Error-path tests verifying 429 TooManyRequestsException for login lockouts and public lookups.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies an attacker IP cannot lock the victim out from another IP, while a distributed attack still can.
         */
        @Test
        void lockoutIsPerIdentifierAndIpWithDistributedCap() {
            // Arrange
            MutableClock clock = mutableClock(Instant.parse("2026-11-10T10:00:00Z"));
            LoginRateLimiter limiter = new LoginRateLimiter(clock, 5, 15, 3, 60);

            // Act
            for (int i = 0; i < 5; i++) {
                limiter.recordLoginFailure("victim@credi.pe", "198.51.100.1");
            }
            limiter.checkLoginAllowed("victim@credi.pe", "203.0.113.9");
            for (int i = 0; i < 20; i++) {
                limiter.recordLoginFailure("victim@credi.pe", "192.0.2." + i);
            }
            Throwable distributed = catchThrowable(() -> limiter.checkLoginAllowed("victim@credi.pe", "203.0.113.9"));

            // Assert
            assertThat(distributed).isInstanceOf(TooManyRequestsException.class);
        }

        /**
         * Verifies identifier lockout triggers after 5 failures while other users on the same IP remain unlocked,
         * and IP spray lockout triggers after 15 failures across accounts.
         */
        @Test
        void locksIdentifierAfterMaxAttemptsAndIpAfterSprayThreshold() {
            // Arrange
            MutableClock clock = mutableClock(Instant.parse("2026-11-10T10:00:00Z"));
            LoginRateLimiter limiter = new LoginRateLimiter(clock, 5, 15, 3, 60);

            // Act
            for (int i = 0; i < 5; i++) {
                limiter.recordLoginFailure("DedIcated@Credi.pe ", "127.0.0.1");
            }
            Throwable idLocked = catchThrowable(() -> limiter.checkLoginAllowed("dedicated@credi.pe", "127.0.0.1"));
            limiter.checkLoginAllowed("admin@credi.pe", "127.0.0.1");

            for (int i = 0; i < 15; i++) {
                limiter.recordLoginFailure("spray-" + i + "@credi.pe", "198.51.100.7");
            }
            Throwable ipLocked = catchThrowable(() -> limiter.checkLoginAllowed("fresh@credi.pe", "198.51.100.7"));

            limiter.checkPublicLookupAllowed("203.0.113.5");
            limiter.checkPublicLookupAllowed("203.0.113.5");
            limiter.checkPublicLookupAllowed("203.0.113.5");
            Throwable publicLocked = catchThrowable(() -> limiter.checkPublicLookupAllowed("203.0.113.5"));

            // Assert
            assertThat(idLocked).isInstanceOf(TooManyRequestsException.class)
                    .hasFieldOrPropertyWithValue("retryAfterSeconds", 900L);
            assertThat(ipLocked).isInstanceOf(TooManyRequestsException.class)
                    .hasFieldOrPropertyWithValue("retryAfterSeconds", 900L);
            assertThat(publicLocked).isInstanceOf(TooManyRequestsException.class)
                    .hasFieldOrPropertyWithValue("retryAfterSeconds", 60L);
        }
    }

    /**
     * Neutral-path tests verifying client IP extraction from proxy headers and null inputs.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies extractClientIp prioritizes X-Forwarded-For, X-Real-IP, and remoteAddr cleanly.
         */
        @Test
        void extractClientIpResolvesHeadersAndNullRequestSafely() {
            // Arrange
            MockHttpServletRequest xffReq = new MockHttpServletRequest();
            xffReq.addHeader("X-Forwarded-For", "203.0.113.10, 10.0.0.1");
            MockHttpServletRequest realIpReq = new MockHttpServletRequest();
            realIpReq.addHeader("X-Real-IP", "198.51.100.20");
            MockHttpServletRequest remoteReq = new MockHttpServletRequest();
            remoteReq.setRemoteAddr("192.0.2.30");

            // Act
            String nullIp = LoginRateLimiter.extractClientIp(null);
            String xffIp = LoginRateLimiter.extractClientIp(xffReq);
            String realIp = LoginRateLimiter.extractClientIp(realIpReq);
            String remoteIp = LoginRateLimiter.extractClientIp(remoteReq);

            // Assert
            assertThat(nullIp).isNull();
            assertThat(xffIp).isEqualTo("203.0.113.10");
            assertThat(realIp).isEqualTo("198.51.100.20");
            assertThat(remoteIp).isEqualTo("192.0.2.30");
        }
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        private void advance(Duration delta) {
            current.updateAndGet(now -> now.plus(delta));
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
            return current.get();
        }
    }
}
