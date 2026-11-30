package com.credi.iam.interfaces.rest;

import com.credi.iam.application.AccountSelfService;
import com.credi.iam.application.dto.AccountProfileResponse;
import com.credi.iam.application.dto.DeactivationRequestPayload;
import com.credi.iam.application.dto.DeactivationRequestResponse;
import com.credi.iam.application.dto.UpdateAccountProfileRequest;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated REST controller exposing self-service profile editing, Ley N. 29733 data notice,
 * live obligations visibility, and debt-guarded account closure requests.
 */
@RestController
@RequestMapping("/api/account/me")
public class AccountSelfServiceController {

    private final AccountSelfService accountSelfService;

    /**
     * Constructs the self-service account controller.
     *
     * @param accountSelfService authenticated account self-service application service
     */
    public AccountSelfServiceController(AccountSelfService accountSelfService) {
        this.accountSelfService = Objects.requireNonNull(
                accountSelfService, "AccountSelfService must not be null.");
    }

    /**
     * Retrieves the authenticated user's profile, pending obligations, and closure eligibility.
     *
     * @return HTTP 200 with self-service account profile details
     */
    @GetMapping
    public ResponseEntity<AccountProfileResponse> getProfile() {
        return ResponseEntity.ok(accountSelfService.getMyProfile());
    }

    /**
     * Updates the authenticated user's display name and bound contact phone and address.
     *
     * @param request validated contact profile update payload
     * @return HTTP 200 with refreshed account profile
     */
    @PutMapping
    public ResponseEntity<AccountProfileResponse> updateProfile(
            @Valid @RequestBody UpdateAccountProfileRequest request) {
        return ResponseEntity.ok(accountSelfService.updateMyProfile(request));
    }

    /**
     * Submits an account deactivation request when no pending obligations or system rules block closure.
     *
     * @param request validated deactivation reason payload
     * @return HTTP 200 with tracking code and SLA details
     */
    @PostMapping("/deactivation-request")
    public ResponseEntity<DeactivationRequestResponse> requestDeactivation(
            @Valid @RequestBody DeactivationRequestPayload request) {
        return ResponseEntity.ok(accountSelfService.requestAccountClosure(request));
    }
}
