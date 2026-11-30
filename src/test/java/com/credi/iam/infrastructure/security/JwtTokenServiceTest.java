package com.credi.iam.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link JwtTokenService} covering HS256 token issuance, parsing,
 * short-secret key derivation, and expiration checks.
 */
class JwtTokenServiceTest {

    private static final String SECRET = "credi-test-secret-key-at-least-32-bytes-long";
    private static final Instant FIXED_NOW = Instant.parse("2026-10-15T12:00:00Z");

    private JwtTokenService jwtTokenService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        jwtTokenService = new JwtTokenService(SECRET, 3_600_000L, 604_800_000L, clock);
    }

    /**
     * Happy-path tests for JWT generation and verification.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that a generated token can be parsed back into the exact AuthenticatedPrincipal.
         */
        @Test
        void generateAndParseTokenRoundTripsPrincipal() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID clientId = UUID.randomUUID();
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    userId, "CLIENTE", storeId, clientId, "cli@credi.pe");

            // Act
            String token = jwtTokenService.generateToken(principal, false);
            Optional<AuthenticatedPrincipal> parsed = jwtTokenService.parsePrincipal(token);

            // Assert
            assertThat(parsed).isPresent();
            assertThat(parsed.get().userId()).isEqualTo(userId);
            assertThat(parsed.get().role()).isEqualTo("CLIENTE");
            assertThat(parsed.get().storeId()).isEqualTo(storeId);
            assertThat(parsed.get().clientId()).isEqualTo(clientId);
            assertThat(parsed.get().email()).isEqualTo("cli@credi.pe");
        }

        /**
         * Verifies that a short secret under 32 bytes is hashed via SHA-256 and round-trips cleanly.
         */
        @Test
        void shortSecretUsesSha256DerivationAndRoundTrips() {
            // Arrange
            JwtTokenService shortSecretService = new JwtTokenService(
                    "short-secret", 3_600_000L, 604_800_000L, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
            AuthenticatedPrincipal sysAdmin = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_SISTEMA", null, null, "root@credi.pe");

            // Act
            String token = shortSecretService.generateToken(sysAdmin, true);
            Optional<AuthenticatedPrincipal> parsed = shortSecretService.parsePrincipal(token);

            // Assert
            assertThat(parsed).isPresent();
            assertThat(parsed.get().storeId()).isNull();
            assertThat(parsed.get().clientId()).isNull();
        }
    }

    /**
     * Error-path tests for malformed, tampered, null, or expired JWTs.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that a tampered or malformed token returns Optional.empty().
         */
        @Test
        void parsePrincipalReturnsEmptyForMalformedToken() {
            // Arrange
            String invalidToken = "not.a.valid.jwt";

            // Act
            Optional<AuthenticatedPrincipal> parsed = jwtTokenService.parsePrincipal(invalidToken);

            // Assert
            assertThat(parsed).isEmpty();
        }

        /**
         * Verifies that an expired token is rejected when verified against a later clock.
         */
        @Test
        void parsePrincipalReturnsEmptyForExpiredToken() {
            // Arrange
            AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                    UUID.randomUUID(), "ADMIN_NEGOCIO", UUID.randomUUID(), null, "admin@credi.pe");
            String token = jwtTokenService.generateToken(principal, false);
            JwtTokenService laterService = new JwtTokenService(
                    SECRET, 3_600_000L, 604_800_000L,
                    Clock.fixed(FIXED_NOW.plusSeconds(7_200), ZoneOffset.UTC));

            // Act
            Optional<AuthenticatedPrincipal> parsed = laterService.parsePrincipal(token);

            // Assert
            assertThat(parsed).isEmpty();
        }

        /**
         * Verifies null secret or null principal throws NullPointerException.
         */
        @Test
        void constructorAndGeneratorRejectNullArguments() {
            // Arrange
            Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

            // Act
            Throwable nullSecretThrown = catchThrowable(
                    () -> new JwtTokenService(null, 1000L, 2000L, clock));
            Throwable nullPrincipalThrown = catchThrowable(
                    () -> jwtTokenService.generateToken(null, false));

            // Assert
            assertThat(nullSecretThrown).isInstanceOf(NullPointerException.class);
            assertThat(nullPrincipalThrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral-path tests for blank/null tokens and expiration calculation.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that blank or null tokens return Optional.empty() and rememberMe extends TTL.
         */
        @Test
        void blankTokenReturnsEmptyAndRememberMeExtendsExpiration() {
            // Arrange
            String blank = "   ";

            // Act
            Optional<AuthenticatedPrincipal> parsedBlank = jwtTokenService.parsePrincipal(blank);
            Optional<AuthenticatedPrincipal> parsedNull = jwtTokenService.parsePrincipal(null);
            long standardSeconds = jwtTokenService.getExpirationSeconds(false);
            long rememberSeconds = jwtTokenService.getExpirationSeconds(true);

            // Assert
            assertThat(parsedBlank).isEmpty();
            assertThat(parsedNull).isEmpty();
            assertThat(standardSeconds).isEqualTo(3600L);
            assertThat(rememberSeconds).isEqualTo(604_800L);
        }
    }
}
