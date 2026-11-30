package com.credi.iam.interfaces.rest;

import com.credi.iam.application.dto.PublicAccountRequestStatusResponse;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.infrastructure.config.ClockConfig;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public REST controller exposing non-enumerating status lookup for trackable account requests.
 */
@RestController
@RequestMapping("/api/public/account-requests")
@SecurityRequirements
public class PublicAccountRequestController {

    private final SolicitudCuentaRepository solicitudCuentaRepository;
    private final LoginRateLimiter loginRateLimiter;

    /**
     * Constructs the public account request status controller with rate limiting.
     *
     * @param solicitudCuentaRepository account request repository
     * @param loginRateLimiter public lookup rate limiter
     */
    @Autowired
    public PublicAccountRequestController(
            SolicitudCuentaRepository solicitudCuentaRepository,
            LoginRateLimiter loginRateLimiter) {
        this.solicitudCuentaRepository = Objects.requireNonNull(
                solicitudCuentaRepository, "SolicitudCuentaRepository must not be null.");
        this.loginRateLimiter = loginRateLimiter != null
                ? loginRateLimiter
                : new LoginRateLimiter(Clock.system(ClockConfig.LIMA_ZONE), 5, 15);
    }

    /**
     * Legacy constructor preserving compatibility with standalone controller tests.
     *
     * @param solicitudCuentaRepository account request repository
     */
    public PublicAccountRequestController(SolicitudCuentaRepository solicitudCuentaRepository) {
        this(solicitudCuentaRepository, null);
    }

    /**
     * Looks up the non-enumerating resolution status of an account request by tracking code.
     *
     * @param trackingCode tracking code such as {@code SOL-2026-XXXXXXXX}
     * @param httpRequest current HTTP request used for IP rate limiting
     * @return HTTP 200 containing non-secret status metadata without user PII
     */
    @GetMapping("/{trackingCode}")
    public ResponseEntity<PublicAccountRequestStatusResponse> getStatus(
            @PathVariable String trackingCode,
            HttpServletRequest httpRequest) {
        loginRateLimiter.checkPublicLookupAllowed(LoginRateLimiter.extractClientIp(httpRequest));
        SolicitudCuenta solicitud = solicitudCuentaRepository
                .findByCodigoSeguimientoIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de cuenta no encontrada."));

        return ResponseEntity.ok(new PublicAccountRequestStatusResponse(
                solicitud.getCodigoSeguimiento(),
                solicitud.getTipo(),
                solicitud.getEstado(),
                solicitud.getCanalContacto(),
                solicitud.getPlazoHoras(),
                solicitud.getNotaResolucion(),
                solicitud.getCreatedAt(),
                solicitud.getResolvedAt()));
    }
}
