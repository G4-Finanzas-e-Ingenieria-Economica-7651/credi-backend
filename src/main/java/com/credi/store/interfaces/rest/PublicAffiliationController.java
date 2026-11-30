package com.credi.store.interfaces.rest;

import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.store.application.StoreAffiliationService;
import com.credi.store.application.dto.CreateStoreAffiliationRequest;
import com.credi.store.application.dto.CreateStoreAffiliationResponse;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.VerifyAffiliationRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public REST controller exposing store affiliation onboarding, 6-digit verification,
 * and tracking status lookup without requiring authentication.
 */
@RestController
@RequestMapping("/api/public/affiliations")
@SecurityRequirements
public class PublicAffiliationController {

    private final StoreAffiliationService storeAffiliationService;
    private final LoginRateLimiter loginRateLimiter;

    /**
     * Constructs the public store affiliation controller with rate limiting.
     *
     * @param storeAffiliationService store affiliation onboarding service
     * @param loginRateLimiter public lookup rate limiter
     */
    @Autowired
    public PublicAffiliationController(
            StoreAffiliationService storeAffiliationService,
            LoginRateLimiter loginRateLimiter) {
        this.storeAffiliationService = Objects.requireNonNull(
                storeAffiliationService, "StoreAffiliationService must not be null.");
        this.loginRateLimiter = loginRateLimiter != null
                ? loginRateLimiter
                : new LoginRateLimiter(Clock.system(ClockConfig.LIMA_ZONE), 5, 15);
    }

    /**
     * Legacy constructor preserving compatibility with standalone controller tests.
     *
     * @param storeAffiliationService store affiliation onboarding service
     */
    public PublicAffiliationController(StoreAffiliationService storeAffiliationService) {
        this(storeAffiliationService, null);
    }

    /**
     * Submits a new prospective store affiliation request.
     *
     * @param request validated store and owner details
     * @return HTTP 201 with tracking code and 6-digit demo verification code
     */
    @PostMapping
    public ResponseEntity<CreateStoreAffiliationResponse> submitAffiliation(
            @Valid @RequestBody CreateStoreAffiliationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(storeAffiliationService.submitAffiliation(request));
    }

    /**
     * Verifies the 6-digit confirmation code for an existing affiliation request.
     *
     * @param trackingCode public tracking code
     * @param request 6-digit verification code payload
     * @return HTTP 200 with updated affiliation status
     */
    @PostMapping("/{trackingCode}/verify")
    public ResponseEntity<StoreAffiliationStatusResponse> verifyAffiliation(
            @PathVariable String trackingCode,
            @Valid @RequestBody VerifyAffiliationRequest request) {
        return ResponseEntity.ok(storeAffiliationService.verifyAffiliation(trackingCode, request));
    }

    /**
     * Rotates and returns a fresh 6-digit verification code for a pending affiliation request.
     *
     * @param trackingCode public tracking code
     * @return HTTP 200 with rotated {@code demoVerificationCode}
     */
    @PostMapping("/{trackingCode}/resend-code")
    public ResponseEntity<StoreAffiliationStatusResponse> resendVerificationCode(
            @PathVariable String trackingCode) {
        return ResponseEntity.ok(storeAffiliationService.resendVerificationCode(trackingCode));
    }

    /**
     * Retrieves the current review status of a store affiliation request by tracking code.
     *
     * @param trackingCode public tracking code
     * @param httpRequest current HTTP request used for IP rate limiting
     * @return HTTP 200 with affiliation status details
     */
    @GetMapping("/{trackingCode}")
    public ResponseEntity<StoreAffiliationStatusResponse> getAffiliationStatus(
            @PathVariable String trackingCode,
            HttpServletRequest httpRequest) {
        loginRateLimiter.checkPublicLookupAllowed(LoginRateLimiter.extractClientIp(httpRequest));
        return ResponseEntity.ok(storeAffiliationService.getAffiliationStatus(trackingCode));
    }
}
