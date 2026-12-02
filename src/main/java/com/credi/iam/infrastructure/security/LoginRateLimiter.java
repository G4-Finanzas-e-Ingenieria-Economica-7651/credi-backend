package com.credi.iam.infrastructure.security;

import com.credi.shared.domain.exception.TooManyRequestsException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * In-memory sliding lockout limiter protecting authentication and public lookup endpoints.
 */
@Component
public class LoginRateLimiter {

    private static final int IP_SPRAY_MULTIPLIER = 3;
    private static final int ACCOUNT_DISTRIBUTED_MULTIPLIER = 4;

    private final Clock clock;
    private final int loginMaxAttempts;
    private final int loginIpMaxAttempts;
    private final Duration loginLockoutDuration;
    private final int publicLookupMaxRequests;
    private final Duration publicLookupWindow;
    private final ConcurrentHashMap<String, Bucket> loginBuckets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WindowBucket> publicBuckets = new ConcurrentHashMap<>();

    /**
     * Constructs the rate limiter with injected clock and configurable lockout thresholds.
     *
     * @param clock deterministic application clock
     * @param loginMaxAttempts consecutive failed logins allowed per identifier before lockout
     * @param loginLockoutMinutes lockout duration in minutes after reaching the failure cap
     * @param publicLookupMaxRequests max public tracking lookups allowed per IP within the window
     * @param publicLookupWindowSeconds fixed window duration in seconds for public tracking lookups
     */
    @Autowired
    public LoginRateLimiter(
            Clock clock,
            @Value("${credi.security.login-max-attempts:5}") int loginMaxAttempts,
            @Value("${credi.security.login-lockout-minutes:15}") int loginLockoutMinutes,
            @Value("${credi.security.public-lookup-max-requests:30}") int publicLookupMaxRequests,
            @Value("${credi.security.public-lookup-window-seconds:60}") int publicLookupWindowSeconds) {
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
        this.loginMaxAttempts = Math.max(1, loginMaxAttempts);
        this.loginIpMaxAttempts = Math.max(this.loginMaxAttempts * IP_SPRAY_MULTIPLIER, this.loginMaxAttempts);
        this.loginLockoutDuration = Duration.ofMinutes(Math.max(1, loginLockoutMinutes));
        this.publicLookupMaxRequests = Math.max(1, publicLookupMaxRequests);
        this.publicLookupWindow = Duration.ofSeconds(Math.max(1, publicLookupWindowSeconds));
    }

    /**
     * Constructs a rate limiter using explicit login lockout parameters and default public limits.
     *
     * @param clock deterministic application clock
     * @param loginMaxAttempts consecutive failed logins allowed per identifier before lockout
     * @param loginLockoutMinutes lockout duration in minutes after reaching the failure cap
     */
    public LoginRateLimiter(Clock clock, int loginMaxAttempts, int loginLockoutMinutes) {
        this(clock, loginMaxAttempts, loginLockoutMinutes, 30, 60);
    }

    /**
     * Verifies whether neither the normalized login identifier nor client IP is currently locked out.
     *
     * @param identifier login username or email
     * @param clientIp client IP address, or {@code null} when unavailable
     * @throws TooManyRequestsException if either bucket is actively locked out
     */
    public void checkLoginAllowed(String identifier, String clientIp) {
        Instant now = Instant.now(clock);
        String idKey = identifierKey(identifier);
        if (idKey != null) {
            String message = "Demasiados intentos fallidos para esta cuenta. Intenta más tarde.";
            enforceNotLocked(idKey, now, message);
            String pairKey = pairKey(idKey, clientIp);
            if (pairKey != null) {
                enforceNotLocked(pairKey, now, message);
            }
        }
        String ipKey = ipKey(clientIp);
        if (ipKey != null) {
            enforceNotLocked(ipKey, now, "Demasiados intentos fallidos desde tu conexión. Intenta más tarde.");
        }
    }

    /**
     * Records a failed login attempt for the identifier and client IP, locking out when thresholds are reached.
     *
     * @param identifier login username or email
     * @param clientIp client IP address, or {@code null} when unavailable
     */
    public void recordLoginFailure(String identifier, String clientIp) {
        Instant now = Instant.now(clock);
        String idKey = identifierKey(identifier);
        if (idKey != null) {
            String pairKey = pairKey(idKey, clientIp);
            incrementFailure(pairKey != null ? pairKey : idKey, loginMaxAttempts, now);
            incrementFailure(idKey, loginMaxAttempts * ACCOUNT_DISTRIBUTED_MULTIPLIER, now);
        }
        String ipKey = ipKey(clientIp);
        if (ipKey != null) {
            incrementFailure(ipKey, loginIpMaxAttempts, now);
        }
    }

    /**
     * Clears consecutive failure counters after a successful authentication.
     *
     * @param identifier authenticated username or email
     * @param clientIp client IP address, or {@code null} when unavailable
     */
    public void recordLoginSuccess(String identifier, String clientIp) {
        String idKey = identifierKey(identifier);
        if (idKey != null) {
            loginBuckets.remove(idKey);
            String pairKey = pairKey(idKey, clientIp);
            if (pairKey != null) {
                loginBuckets.remove(pairKey);
            }
        }
        String ipKey = ipKey(clientIp);
        if (ipKey != null) {
            loginBuckets.remove(ipKey);
        }
    }

    /**
     * Enforces rate limiting on public tracking lookups per client IP.
     *
     * @param clientIp client IP address
     * @throws TooManyRequestsException if the per-window public lookup quota is exceeded
     */
    public void checkPublicLookupAllowed(String clientIp) {
        String ip = normalizeIp(clientIp);
        if (ip == null) {
            return;
        }
        Instant now = Instant.now(clock);
        String key = "pub:" + ip;
        publicBuckets.compute(key, (k, existing) -> {
            if (existing == null || !now.isBefore(existing.windowEnd)) {
                return new WindowBucket(1, now.plus(publicLookupWindow));
            }
            if (existing.count >= publicLookupMaxRequests) {
                long retrySeconds = Math.max(1L, Duration.between(now, existing.windowEnd).toSeconds());
                throw new TooManyRequestsException(
                        "Demasiadas consultas públicas seguidas. Intenta nuevamente en unos segundos.",
                        retrySeconds);
            }
            return new WindowBucket(existing.count + 1, existing.windowEnd);
        });
    }

    /**
     * Clears every login lockout and public lookup window (used after a demo data restore).
     */
    public void reset() {
        loginBuckets.clear();
        publicBuckets.clear();
    }

    /**
     * Extracts the originating client IP from proxy headers or the servlet remote address.
     *
     * @param request current HTTP request
     * @return client IP string or {@code null}
     */
    public static String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private void enforceNotLocked(String key, Instant now, String message) {
        Bucket bucket = loginBuckets.get(key);
        if (bucket == null || bucket.lockedUntil == null) {
            return;
        }
        if (now.isBefore(bucket.lockedUntil)) {
            long retrySeconds = Math.max(1L, Duration.between(now, bucket.lockedUntil).toSeconds());
            throw new TooManyRequestsException(message, retrySeconds);
        }
        // Expired lockout resets so the caller receives a clean attempt window.
        loginBuckets.remove(key, bucket);
    }

    private void incrementFailure(String key, int threshold, Instant now) {
        loginBuckets.compute(key, (k, existing) -> {
            if (existing == null || (existing.lockedUntil != null && !now.isBefore(existing.lockedUntil))) {
                int count = 1;
                Instant lockUntil = count >= threshold ? now.plus(loginLockoutDuration) : null;
                return new Bucket(count, lockUntil);
            }
            int nextCount = existing.failures + 1;
            Instant lockUntil = nextCount >= threshold ? now.plus(loginLockoutDuration) : existing.lockedUntil;
            return new Bucket(nextCount, lockUntil);
        });
    }

    private String identifierKey(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return null;
        }
        return "id:" + identifier.trim().toLowerCase(Locale.ROOT);
    }

    private String pairKey(String idKey, String clientIp) {
        String ip = normalizeIp(clientIp);
        return ip != null ? "pair:" + idKey + "|" + ip : null;
    }

    private String ipKey(String clientIp) {
        String ip = normalizeIp(clientIp);
        return ip != null ? "ip:" + ip : null;
    }

    private String normalizeIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return null;
        }
        return clientIp.trim();
    }

    private record Bucket(int failures, Instant lockedUntil) {
    }

    private record WindowBucket(int count, Instant windowEnd) {
    }
}
