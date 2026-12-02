package com.credi.demo.interfaces.rest;

import com.credi.demo.application.DemoCheckpointService;
import com.credi.demo.application.DemoCheckpointService.CheckpointInfo;
import com.credi.demo.application.DemoCheckpointService.DemoCounts;
import com.credi.demo.application.DemoCheckpointService.RestoreResult;
import com.credi.demo.infrastructure.DemoAccessGuard;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Presenter console endpoints: status, restore points and reset to seed data.
 *
 * <p>Every call requires the {@code X-Demo-Key} header. The endpoints answer 404 when demo mode
 * is disabled on the server, and they are hidden from the public OpenAPI document.</p>
 */
@Hidden
@RestController
@RequestMapping("/api/demo")
public class DemoController {

    /** Header carrying the shared demo key. */
    public static final String KEY_HEADER = "X-Demo-Key";

    private final DemoAccessGuard accessGuard;
    private final DemoCheckpointService checkpointService;
    private final Clock clock;

    /**
     * Constructs the controller.
     *
     * @param accessGuard demo key guard
     * @param checkpointService restore point service
     * @param clock application business clock
     */
    public DemoController(DemoAccessGuard accessGuard, DemoCheckpointService checkpointService, Clock clock) {
        this.accessGuard = Objects.requireNonNull(accessGuard, "DemoAccessGuard must not be null.");
        this.checkpointService = Objects.requireNonNull(checkpointService, "DemoCheckpointService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Console status payload.
     *
     * @param enabled whether demo mode is enabled
     * @param systemDate business date of the application clock
     * @param systemDateTime business date-time of the application clock
     * @param checkpoints saved restore points
     * @param counts current client, purchase and payment counts
     */
    public record DemoStatusResponse(
            boolean enabled,
            LocalDate systemDate,
            OffsetDateTime systemDateTime,
            List<CheckpointInfo> checkpoints,
            DemoCounts counts) {
    }

    /**
     * Restore outcome payload.
     *
     * @param restored restored point name
     * @param removedCheckpoints step points deleted after the restore
     * @param status console status after the restore
     */
    public record DemoRestoreResponse(String restored, List<String> removedCheckpoints, DemoStatusResponse status) {
    }

    /**
     * Returns the console status.
     *
     * @param key demo key header
     * @param request current HTTP request (client IP for throttling)
     * @return status payload
     */
    @GetMapping("/status")
    public ResponseEntity<DemoStatusResponse> status(
            @RequestHeader(value = KEY_HEADER, required = false) String key,
            HttpServletRequest request) {
        accessGuard.verify(key, LoginRateLimiter.extractClientIp(request));
        return ResponseEntity.ok(buildStatus());
    }

    /**
     * Saves or overwrites a restore point with the current database state.
     *
     * @param key demo key header
     * @param name restore point name
     * @param step optional script step
     * @param request current HTTP request (client IP for throttling)
     * @return saved restore point
     */
    @PutMapping("/checkpoints/{name}")
    public ResponseEntity<CheckpointInfo> saveCheckpoint(
            @RequestHeader(value = KEY_HEADER, required = false) String key,
            @PathVariable("name") String name,
            @RequestParam(value = "step", required = false) Integer step,
            HttpServletRequest request) {
        accessGuard.verify(key, LoginRateLimiter.extractClientIp(request));
        return ResponseEntity.ok(checkpointService.saveCheckpoint(name, step));
    }

    /**
     * Restores a saved restore point.
     *
     * @param key demo key header
     * @param name restore point name
     * @param request current HTTP request (client IP for throttling)
     * @return restore outcome
     */
    @PostMapping("/checkpoints/{name}/restore")
    public ResponseEntity<DemoRestoreResponse> restoreCheckpoint(
            @RequestHeader(value = KEY_HEADER, required = false) String key,
            @PathVariable("name") String name,
            HttpServletRequest request) {
        accessGuard.verify(key, LoginRateLimiter.extractClientIp(request));
        return ResponseEntity.ok(toResponse(checkpointService.restoreCheckpoint(name)));
    }

    /**
     * Restores the original seed data.
     *
     * @param key demo key header
     * @param request current HTTP request (client IP for throttling)
     * @return restore outcome
     */
    @PostMapping("/reset")
    public ResponseEntity<DemoRestoreResponse> reset(
            @RequestHeader(value = KEY_HEADER, required = false) String key,
            HttpServletRequest request) {
        accessGuard.verify(key, LoginRateLimiter.extractClientIp(request));
        return ResponseEntity.ok(toResponse(checkpointService.resetToSeed()));
    }

    /**
     * Exports the current database state as restore point JSON (used to build the seed baseline).
     * Disabled unless {@code credi.demo.snapshot-enabled=true}.
     *
     * @param key demo key header
     * @param request current HTTP request (client IP for throttling)
     * @return restore point JSON
     */
    @GetMapping(value = "/snapshot", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> snapshot(
            @RequestHeader(value = KEY_HEADER, required = false) String key,
            HttpServletRequest request) {
        accessGuard.verifySnapshot(key, LoginRateLimiter.extractClientIp(request));
        return ResponseEntity.ok(checkpointService.exportSnapshot());
    }

    private DemoRestoreResponse toResponse(RestoreResult result) {
        return new DemoRestoreResponse(result.restored(), result.removedCheckpoints(), buildStatus());
    }

    private DemoStatusResponse buildStatus() {
        return new DemoStatusResponse(
                true,
                LocalDate.now(clock),
                OffsetDateTime.now(clock),
                checkpointService.listCheckpoints(),
                checkpointService.counts());
    }
}
