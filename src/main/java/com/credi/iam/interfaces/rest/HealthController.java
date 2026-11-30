package com.credi.iam.interfaces.rest;

import com.credi.shared.infrastructure.config.ClockConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight unauthenticated health probe endpoints for container orchestration and uptime checks.
 */
@RestController
public class HealthController {

    private final Clock clock;

    /**
     * Constructs the health probe controller defaulting to the Lima system clock.
     */
    public HealthController() {
        this(Clock.system(ClockConfig.LIMA_ZONE));
    }

    /**
     * Constructs the health probe controller using the injected deterministic application clock.
     *
     * @param clock application clock anchored to the operational timezone
     */
    @Autowired
    public HealthController(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Returns HTTP 200 with application readiness status and operational clock metadata.
     *
     * @return status payload with {@code status}, {@code serverTime}, {@code operationalDate}, and {@code fixedClock}
     */
    @SecurityRequirements
    @GetMapping({"/api/health", "/actuator/health"})
    public ResponseEntity<Map<String, Object>> health() {
        boolean fixedClock = clock.getClass().getSimpleName().contains("Fixed");
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "serverTime", OffsetDateTime.now(clock).toString(),
                "operationalDate", LocalDate.now(clock).toString(),
                "fixedClock", fixedClock));
    }
}
