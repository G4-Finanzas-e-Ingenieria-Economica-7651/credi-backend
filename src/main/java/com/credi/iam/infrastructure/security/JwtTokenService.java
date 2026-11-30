package com.credi.iam.infrastructure.security;

import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Signs and verifies HS256 JWT bearer tokens anchored to the application {@link Clock}.
 *
 * <p>Embeds multi-tenant claims ({@code role}, {@code storeId}, {@code clientId}, {@code email})
 * and validates token expiration against the same deterministic clock used across the domain.</p>
 */
@Service
public class JwtTokenService {

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey secretKey;
    private final long defaultExpirationMs;
    private final long rememberExpirationMs;
    private final Clock clock;

    /**
     * Constructs the JWT token service from configured signing key and expiration settings.
     *
     * @param secret signing key material (at least 256 bits recommended)
     * @param defaultExpirationMs standard session lifetime in milliseconds
     * @param rememberExpirationMs extended session lifetime when {@code rememberMe} is active
     * @param clock deterministic application clock
     */
    public JwtTokenService(
            @Value("${credi.jwt.secret}") String secret,
            @Value("${credi.jwt.expiration-ms:86400000}") long defaultExpirationMs,
            @Value("${credi.jwt.remember-expiration-ms:604800000}") long rememberExpirationMs,
            Clock clock) {
        Objects.requireNonNull(secret, "JWT secret must not be null.");
        this.secretKey = buildSigningKey(secret);
        this.defaultExpirationMs = defaultExpirationMs;
        this.rememberExpirationMs = rememberExpirationMs;
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Issues an HS256 JWT containing the authenticated principal's tenant claims.
     *
     * @param principal authenticated user identity and tenant bindings
     * @param rememberMe whether to apply extended session expiration
     * @return compact signed JWT token string
     */
    public String generateToken(AuthenticatedPrincipal principal, boolean rememberMe) {
        Objects.requireNonNull(principal, "Authenticated principal must not be null.");
        long ttlMs = resolveExpirationMs(rememberMe);
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plusMillis(ttlMs);

        var builder = Jwts.builder()
                .subject(principal.userId().toString())
                .claim("role", principal.role())
                .claim("email", principal.email())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt));

        if (principal.storeId() != null) {
            builder.claim("storeId", principal.storeId().toString());
        }
        if (principal.clientId() != null) {
            builder.claim("clientId", principal.clientId().toString());
        }
        return builder.signWith(secretKey, Jwts.SIG.HS256).compact();
    }

    /**
     * Returns the configured session lifetime in seconds for login responses.
     *
     * @param rememberMe whether extended remember-me expiration applies
     * @return lifetime in seconds
     */
    public long getExpirationSeconds(boolean rememberMe) {
        return resolveExpirationMs(rememberMe) / 1000L;
    }

    /**
     * Parses and verifies a signed JWT bearer token against the application clock.
     *
     * @param token compact JWT token string
     * @return extracted {@link AuthenticatedPrincipal}, or empty if invalid or expired
     */
    public Optional<AuthenticatedPrincipal> parsePrincipal(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .clock(() -> Date.from(Instant.now(clock)))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            UUID userId = UUID.fromString(claims.getSubject());
            String role = claims.get("role", String.class);
            String email = claims.get("email", String.class);
            UUID storeId = parseOptionalUuid(claims.get("storeId", String.class));
            UUID clientId = parseOptionalUuid(claims.get("clientId", String.class));

            return Optional.of(new AuthenticatedPrincipal(userId, role, storeId, clientId, email));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private long resolveExpirationMs(boolean rememberMe) {
        return rememberMe ? rememberExpirationMs : defaultExpirationMs;
    }

    private UUID parseOptionalUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return UUID.fromString(value);
    }

    private SecretKey buildSigningKey(String rawSecret) {
        byte[] keyBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length >= MIN_SECRET_BYTES) {
            return Keys.hmacShaKeyFor(keyBytes);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Keys.hmacShaKeyFor(digest.digest(keyBytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable.", ex);
        }
    }
}
