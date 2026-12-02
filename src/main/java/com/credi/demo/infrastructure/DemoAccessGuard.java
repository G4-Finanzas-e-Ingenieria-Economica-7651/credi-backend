package com.credi.demo.infrastructure;

import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.TooManyRequestsException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Protects the presenter (demo) endpoints with a shared key configured on the server.
 *
 * <p>The feature is disabled unless {@code credi.demo.enabled=true} and a key of at least
 * {@value #MIN_KEY_LENGTH} characters is configured. Keys are compared as SHA-256 digests in
 * constant time. Invalid attempts are throttled per client IP using the wall clock, because the
 * business clock may be frozen for demos.</p>
 */
@Component
public class DemoAccessGuard {

    /** Minimum accepted key length. */
    public static final int MIN_KEY_LENGTH = 12;

    static final int MAX_FAILURES_PER_WINDOW = 10;
    static final Duration FAILURE_WINDOW = Duration.ofMinutes(1);
    static final int MAX_TRACKED_CLIENTS = 1_000;

    private static final Logger LOGGER = LoggerFactory.getLogger(DemoAccessGuard.class);
    private static final String UNKNOWN_CLIENT = "unknown";

    private final boolean enabled;
    private final boolean snapshotEnabled;
    private final byte[] keyDigest;
    private final Clock wallClock;
    private final Map<String, Deque<Instant>> failuresByClient = new HashMap<>();

    /**
     * Constructs the guard from application properties using the system wall clock.
     *
     * @param enabled whether demo mode was requested
     * @param key shared demo key
     * @param snapshotEnabled whether the full-database export endpoint is allowed
     */
    @Autowired
    public DemoAccessGuard(
            @Value("${credi.demo.enabled:false}") boolean enabled,
            @Value("${credi.demo.key:}") String key,
            @Value("${credi.demo.snapshot-enabled:false}") boolean snapshotEnabled) {
        this(enabled, key, snapshotEnabled, Clock.systemUTC());
    }

    /**
     * Constructs the guard with an explicit wall clock (used by tests).
     *
     * @param enabled whether demo mode was requested
     * @param key shared demo key
     * @param snapshotEnabled whether the full-database export endpoint is allowed
     * @param wallClock real-time clock for throttling
     */
    public DemoAccessGuard(boolean enabled, String key, boolean snapshotEnabled, Clock wallClock) {
        this.wallClock = Objects.requireNonNull(wallClock, "Clock must not be null.");
        String normalizedKey = key == null ? "" : key.trim();
        boolean validKey = normalizedKey.length() >= MIN_KEY_LENGTH;
        if (enabled && !validKey) {
            LOGGER.warn("Demo mode requested but CREDI_DEMO_KEY is shorter than {} characters; demo mode disabled.",
                    MIN_KEY_LENGTH);
        }
        this.enabled = enabled && validKey;
        this.snapshotEnabled = this.enabled && snapshotEnabled;
        this.keyDigest = sha256(normalizedKey);
    }

    /**
     * Indicates whether the demo endpoints are available.
     *
     * @return {@code true} when enabled with a valid key
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Verifies the provided key for the given client.
     *
     * @param providedKey value of the {@code X-Demo-Key} header
     * @param clientIp originating client IP, or {@code null}
     * @throws ResourceNotFoundException if demo mode is disabled
     * @throws TooManyRequestsException if this client sent too many invalid keys recently
     * @throws UnauthorizedTenantAccessException if the key does not match
     */
    public void verify(String providedKey, String clientIp) {
        if (!enabled) {
            throw new ResourceNotFoundException("DEMO_DISABLED", "El modo demo no está habilitado en este servidor.");
        }
        boolean matches = MessageDigest.isEqual(keyDigest, sha256(providedKey == null ? "" : providedKey.trim()));
        String client = clientIp == null || clientIp.isBlank() ? UNKNOWN_CLIENT : clientIp.trim();
        synchronized (failuresByClient) {
            Instant now = wallClock.instant();
            Deque<Instant> failures = failuresByClient.get(client);
            if (failures != null) {
                Instant threshold = now.minus(FAILURE_WINDOW);
                while (!failures.isEmpty() && failures.peekFirst().isBefore(threshold)) {
                    failures.removeFirst();
                }
                if (failures.isEmpty()) {
                    failuresByClient.remove(client);
                } else if (failures.size() >= MAX_FAILURES_PER_WINDOW) {
                    long retry = Math.max(1L,
                            Duration.between(now, failures.peekFirst().plus(FAILURE_WINDOW)).toSeconds());
                    throw new TooManyRequestsException(
                            "DEMO_KEY_THROTTLED", "Demasiados intentos con clave demo inválida.", retry);
                }
            }
            if (!matches) {
                if (failuresByClient.size() >= MAX_TRACKED_CLIENTS && !failuresByClient.containsKey(client)) {
                    failuresByClient.clear();
                }
                failuresByClient.computeIfAbsent(client, k -> new ArrayDeque<>()).addLast(now);
                throw new UnauthorizedTenantAccessException("DEMO_KEY_INVALID", "Clave demo inválida.");
            }
        }
    }

    /**
     * Verifies the key and that the full-database export is allowed on this server.
     *
     * @param providedKey value of the {@code X-Demo-Key} header
     * @param clientIp originating client IP, or {@code null}
     * @throws ResourceNotFoundException if demo mode or the export is disabled
     */
    public void verifySnapshot(String providedKey, String clientIp) {
        verify(providedKey, clientIp);
        if (!snapshotEnabled) {
            throw new ResourceNotFoundException(
                    "DEMO_SNAPSHOT_DISABLED", "La exportación completa está deshabilitada en este servidor.");
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available.", ex);
        }
    }
}
