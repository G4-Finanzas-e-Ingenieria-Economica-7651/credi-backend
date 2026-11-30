package com.credi.iam.interfaces.rest;

import com.credi.iam.application.AuthService;
import com.credi.iam.application.dto.AuthSessionResponse;
import com.credi.iam.application.dto.ChangePasswordRequest;
import com.credi.iam.application.dto.ChangePasswordResponse;
import com.credi.iam.application.dto.LoginRequest;
import com.credi.iam.application.dto.RecoverPasswordRequest;
import com.credi.iam.application.dto.RecoverPasswordResponse;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing authentication, current session inspection, and password recovery endpoints.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    /**
     * Constructs the authentication controller.
     *
     * @param authService IAM authentication service
     */
    public AuthController(AuthService authService) {
        this.authService = Objects.requireNonNull(authService, "AuthService must not be null.");
    }

    /**
     * Authenticates a user against the requested profile and returns an HS256 JWT session payload.
     *
     * @param request login credentials and profile selection
     * @param httpRequest servlet request used to extract client IP for rate limiting
     * @return HTTP 200 containing the JWT bearer token and user session details
     */
    @SecurityRequirements
    @PostMapping("/login")
    public ResponseEntity<AuthSessionResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.login(request, LoginRateLimiter.extractClientIp(httpRequest)));
    }

    /**
     * Returns the session profile of the currently authenticated user.
     *
     * @return HTTP 200 with authenticated user session details
     */
    @GetMapping("/me")
    public ResponseEntity<AuthSessionResponse> me() {
        return ResponseEntity.ok(authService.getCurrentUser());
    }

    /**
     * Registers a non-enumerating password recovery request in the audit trail.
     *
     * @param request recovery identifier payload
     * @return HTTP 200 with non-secret recovery instructions
     */
    @SecurityRequirements
    @PostMapping("/recover-request")
    public ResponseEntity<RecoverPasswordResponse> recoverRequest(
            @Valid @RequestBody RecoverPasswordRequest request) {
        return ResponseEntity.ok(authService.requestPasswordRecovery(request));
    }

    /**
     * Allows the authenticated user to rotate their own password securely.
     *
     * @param request current and new password payload
     * @return HTTP 200 non-secret confirmation message
     */
    @PostMapping("/change-password")
    public ResponseEntity<ChangePasswordResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok(authService.changePassword(request));
    }
}
