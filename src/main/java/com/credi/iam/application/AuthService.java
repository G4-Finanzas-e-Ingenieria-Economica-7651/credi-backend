package com.credi.iam.application;

import com.credi.audit.AuditLogService;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.iam.application.dto.AuthSessionResponse;
import com.credi.iam.application.dto.ChangePasswordRequest;
import com.credi.iam.application.dto.ChangePasswordResponse;
import com.credi.iam.application.dto.LoginRequest;
import com.credi.iam.application.dto.RecoverPasswordRequest;
import com.credi.iam.application.dto.RecoverPasswordResponse;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.JwtTokenService;
import com.credi.iam.infrastructure.security.LoginRateLimiter;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service orchestrating profile-validated authentication, session inspection,
 * and non-enumerating password recovery requests.
 */
@Service
public class AuthService {

    private static final String RECOVER_MESSAGE =
            "Solicitud registrada. Si tu cuenta existe, contacta al administrador de tu tienda "
                    + "o soporte Credi para emitir una clave temporal.";
    private static final String RECOVER_SUPPORT_NOTE =
            "Por seguridad, las claves temporales se entregan únicamente tras verificación presencial.";
    private static final String SUPPORT_CHANNEL =
            "Mesa de ayuda Credi: soporte@credi.pe | Tel. +51 1 640-2026 "
                    + "| Verificacion presencial con DNI en tienda o administracion";
    private static final int RECOVERY_SLA_HOURS = 24;
    private static final int TRACKING_SUFFIX_LENGTH = 8;
    private static final String TRACKING_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;
    private final ClienteRepository clienteRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final AuditLogService auditLogService;
    private final SolicitudCuentaRepository solicitudCuentaRepository;
    private final LoginRateLimiter loginRateLimiter;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Constructs the authentication service with identity, tenant, cryptography,
     * request tracking, rate limiting, clock, and audit dependencies.
     *
     * @param usuarioRepository user account repository
     * @param tiendaRepository store tenant repository
     * @param clienteRepository customer repository for client portal bindings
     * @param passwordEncoder BCrypt password verifier
     * @param jwtTokenService HS256 JWT token issuer
     * @param auditLogService sanitized audit trail service
     * @param solicitudCuentaRepository trackable account request repository
     * @param loginRateLimiter consecutive failed login rate limiter
     * @param clock deterministic application clock
     */
    @Autowired
    public AuthService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ClienteRepository clienteRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            AuditLogService auditLogService,
            SolicitudCuentaRepository solicitudCuentaRepository,
            LoginRateLimiter loginRateLimiter,
            Clock clock) {
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "PasswordEncoder must not be null.");
        this.jwtTokenService = Objects.requireNonNull(jwtTokenService, "JwtTokenService must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.solicitudCuentaRepository = solicitudCuentaRepository;
        Clock effectiveClock = clock != null ? clock : Clock.system(ClockConfig.LIMA_ZONE);
        this.clock = effectiveClock;
        this.loginRateLimiter = loginRateLimiter != null
                ? loginRateLimiter
                : new LoginRateLimiter(effectiveClock, 5, 15);
    }

    /**
     * Legacy constructor preserving compatibility with existing unit tests.
     *
     * @param usuarioRepository user account repository
     * @param tiendaRepository store tenant repository
     * @param clienteRepository customer repository for client portal bindings
     * @param passwordEncoder BCrypt password verifier
     * @param jwtTokenService HS256 JWT token issuer
     * @param auditLogService sanitized audit trail service
     * @param solicitudCuentaRepository trackable account request repository
     * @param clock deterministic application clock
     */
    public AuthService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ClienteRepository clienteRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            AuditLogService auditLogService,
            SolicitudCuentaRepository solicitudCuentaRepository,
            Clock clock) {
        this(
                usuarioRepository,
                tiendaRepository,
                clienteRepository,
                passwordEncoder,
                jwtTokenService,
                auditLogService,
                solicitudCuentaRepository,
                null,
                clock);
    }

    /**
     * Legacy constructor preserving compatibility with existing unit tests.
     *
     * @param usuarioRepository user account repository
     * @param tiendaRepository store tenant repository
     * @param clienteRepository customer repository for client portal bindings
     * @param passwordEncoder BCrypt password verifier
     * @param jwtTokenService HS256 JWT token issuer
     * @param auditLogService sanitized audit trail service
     */
    public AuthService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ClienteRepository clienteRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService jwtTokenService,
            AuditLogService auditLogService) {
        this(
                usuarioRepository,
                tiendaRepository,
                clienteRepository,
                passwordEncoder,
                jwtTokenService,
                auditLogService,
                null,
                Clock.system(ClockConfig.LIMA_ZONE));
    }

    /**
     * Authenticates a user against the requested profile without explicit client IP metadata.
     *
     * @param request login credentials and target profile
     * @return authenticated session payload with signed JWT token
     */
    public AuthSessionResponse login(LoginRequest request) {
        return login(request, null);
    }

    /**
     * Authenticates a user against the requested profile, enforces rate limiting,
     * verifies store and user status, records an audit event without credential leakage,
     * and issues a signed JWT.
     *
     * @param request login credentials and target profile
     * @param clientIp originating client IP address for rate limiting, or {@code null}
     * @return authenticated session payload with signed JWT token
     * @throws BadCredentialsException if identifier, password, or profile does not match
     * @throws UnauthorizedTenantAccessException if user or affiliated store is inactive or blocked
     * @throws BusinessRuleViolationException if the requested profile code is unknown
     */
    public AuthSessionResponse login(LoginRequest request, String clientIp) {
        String expectedRole = resolveExpectedRole(request.profile());
        String normalizedIdentifier = request.identifier().trim();
        boolean rememberMe = Boolean.TRUE.equals(request.rememberMe());

        loginRateLimiter.checkLoginAllowed(normalizedIdentifier, clientIp);

        Usuario user = usuarioRepository.findByCorreoIgnoreCase(normalizedIdentifier)
                .orElse(null);

        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginRateLimiter.recordLoginFailure(normalizedIdentifier, clientIp);
            auditFailedLogin(user, normalizedIdentifier, expectedRole, "INVALID_CREDENTIALS");
            throw new BadCredentialsException("Credenciales inválidas.");
        }

        String actualRole = user.getRol().getNombre();
        if (!actualRole.equals(expectedRole)) {
            loginRateLimiter.recordLoginFailure(normalizedIdentifier, clientIp);
            auditFailedLogin(user, normalizedIdentifier, expectedRole, "PROFILE_MISMATCH");
            throw new BadCredentialsException("El perfil seleccionado no coincide con la cuenta.");
        }

        if (user.getEstado() != UserStatus.ACTIVO) {
            loginRateLimiter.recordLoginFailure(normalizedIdentifier, clientIp);
            auditFailedLogin(user, normalizedIdentifier, expectedRole, "USER_" + user.getEstado());
            throw new UnauthorizedTenantAccessException(
                    "ACCOUNT_INACTIVE",
                    "Tu cuenta se encuentra inactiva o bloqueada. Contacta al administrador.");
        }

        String storeName = null;
        if ("ADMIN_NEGOCIO".equals(actualRole) || "CLIENTE".equals(actualRole)) {
            if (user.getStoreId() == null) {
                throw new UnauthorizedTenantAccessException(
                        "MISSING_STORE_SCOPE", "La cuenta no está vinculada a ningún comercio.");
            }
            Tienda tienda = tiendaRepository.findById(user.getStoreId())
                    .orElseThrow(() -> new UnauthorizedTenantAccessException(
                            "STORE_NOT_FOUND", "El comercio asociado no existe."));
            if (tienda.getEstado() != StoreStatus.ACTIVA) {
                loginRateLimiter.recordLoginFailure(normalizedIdentifier, clientIp);
                auditFailedLogin(user, normalizedIdentifier, expectedRole, "STORE_INACTIVE");
                throw new UnauthorizedTenantAccessException(
                        "STORE_INACTIVE",
                        "El comercio asociado se encuentra dado de baja o inactivo.");
            }
            storeName = tienda.getNombreComercial();
        }

        UUID clientId = null;
        String clientCode = null;
        if ("CLIENTE".equals(actualRole)) {
            Cliente cliente = clienteRepository.findByUserId(user.getIdUsuario())
                    .orElseThrow(() -> new UnauthorizedTenantAccessException(
                            "MISSING_CLIENT_PROFILE",
                            "La cuenta no posee una ficha de cliente crediticio vinculada."));
            clientId = cliente.getIdCliente();
            clientCode = cliente.getCodigoCliente();
        }

        loginRateLimiter.recordLoginSuccess(normalizedIdentifier, clientIp);

        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                user.getIdUsuario(),
                actualRole,
                user.getStoreId(),
                clientId,
                user.getCorreo());

        String token = jwtTokenService.generateToken(principal, rememberMe);

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("role", actualRole);
        auditDetails.put("identifier", user.getCorreo());
        auditDetails.put("rememberMe", rememberMe);
        auditLogService.log(
                user.getIdUsuario(),
                user.getStoreId(),
                "LOGIN",
                "USUARIO",
                user.getIdUsuario(),
                auditDetails);

        return new AuthSessionResponse(
                token,
                user.getIdUsuario(),
                actualRole,
                user.getNombreCompleto(),
                user.getCorreo(),
                user.getStoreId(),
                storeName,
                clientId,
                clientCode,
                user.isMustChangePassword());
    }

    /**
     * Resolves the active session profile for the currently authenticated JWT principal.
     *
     * @return current authenticated session DTO
     * @throws ResourceNotFoundException if the authenticated user record no longer exists
     */
    @Transactional(readOnly = true)
    public AuthSessionResponse getCurrentUser() {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        Usuario user = usuarioRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Usuario autenticado no encontrado."));

        String storeName = null;
        if (user.getStoreId() != null) {
            storeName = tiendaRepository.findById(user.getStoreId())
                    .map(Tienda::getNombreComercial)
                    .orElse(null);
        }

        UUID clientId = null;
        String clientCode = null;
        if ("CLIENTE".equals(user.getRol().getNombre())) {
            Cliente cliente = clienteRepository.findByUserId(user.getIdUsuario()).orElse(null);
            if (cliente != null) {
                clientId = cliente.getIdCliente();
                clientCode = cliente.getCodigoCliente();
            }
        }

        return new AuthSessionResponse(
                "",
                user.getIdUsuario(),
                user.getRol().getNombre(),
                user.getNombreCompleto(),
                user.getCorreo(),
                user.getStoreId(),
                storeName,
                clientId,
                clientCode,
                user.isMustChangePassword());
    }

    /**
     * Persists a trackable password recovery request, audits it, and returns a non-enumerating guidance response.
     *
     * @param request recovery identifier and optional profile
     * @return uniform non-secret confirmation message with tracking code and support channel
     */
    @Transactional
    public RecoverPasswordResponse requestPasswordRecovery(RecoverPasswordRequest request) {
        String trimmedIdentifier = request.identifier().trim();
        Usuario user = usuarioRepository.findByCorreoIgnoreCase(trimmedIdentifier).orElse(null);

        String trackingCode = generateRecoveryTrackingCode();
        String requestedProfile = request.profile() != null && !request.profile().isBlank()
                ? request.profile().trim().toUpperCase(Locale.ROOT)
                : null;

        if (solicitudCuentaRepository != null) {
            SolicitudCuenta solicitud = new SolicitudCuenta(
                    trackingCode,
                    AccountRequestType.RECUPERACION_CLAVE,
                    trimmedIdentifier.toLowerCase(Locale.ROOT),
                    user != null ? user.getIdUsuario() : null,
                    user != null ? user.getStoreId() : null,
                    requestedProfile != null
                            ? "Recuperacion solicitada para perfil " + requestedProfile
                            : "Recuperacion de clave",
                    BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    SUPPORT_CHANNEL,
                    RECOVERY_SLA_HOURS,
                    LocalDateTime.now(clock));
            solicitudCuentaRepository.save(solicitud);
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("identifier", trimmedIdentifier.toLowerCase(Locale.ROOT));
        details.put("trackingCode", trackingCode);
        if (requestedProfile != null) {
            details.put("requestedProfile", requestedProfile);
        }

        auditLogService.log(
                user != null ? user.getIdUsuario() : null,
                user != null ? user.getStoreId() : null,
                "SOLICITUD_RECUPERACION",
                "USUARIO",
                user != null ? user.getIdUsuario() : null,
                details);

        return new RecoverPasswordResponse(
                RECOVER_MESSAGE,
                RECOVER_SUPPORT_NOTE,
                trackingCode,
                SUPPORT_CHANNEL,
                RECOVERY_SLA_HOURS);
    }

    private String generateRecoveryTrackingCode() {
        String prefix = "SOL-" + LocalDate.now(clock).getYear() + "-";
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder suffix = new StringBuilder(TRACKING_SUFFIX_LENGTH);
            for (int i = 0; i < TRACKING_SUFFIX_LENGTH; i++) {
                suffix.append(TRACKING_ALPHABET.charAt(random.nextInt(TRACKING_ALPHABET.length())));
            }
            String candidate = prefix + suffix;
            if (solicitudCuentaRepository == null
                    || !solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, TRACKING_SUFFIX_LENGTH)
                .toUpperCase(Locale.ROOT);
    }

    /**
     * Updates the currently authenticated user's password after verifying the current secret
     * and preventing immediate password reuse.
     *
     * @param request current and new password payload
     * @return non-secret confirmation message
     * @throws ResourceNotFoundException if the authenticated user record no longer exists
     * @throws BusinessRuleViolationException if current password fails verification or matches new password
     */
    @Transactional
    public ChangePasswordResponse changePassword(ChangePasswordRequest request) {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        Usuario user = usuarioRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Usuario autenticado no encontrado."));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleViolationException(
                    "INVALID_CURRENT_PASSWORD",
                    "La contraseña actual es incorrecta.");
        }
        if (request.newPassword().equals(request.currentPassword())
                || passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleViolationException(
                    "PASSWORD_REUSE_NOT_ALLOWED",
                    "La nueva contraseña debe ser diferente a la contraseña actual.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        usuarioRepository.save(user);

        auditLogService.log(
                user.getIdUsuario(),
                user.getStoreId(),
                "CAMBIAR_CONTRASENA",
                "USUARIO",
                user.getIdUsuario(),
                Map.of(
                        "correo", user.getCorreo(),
                        "rol", user.getRol().getNombre()));

        return new ChangePasswordResponse("Tu contraseña se actualizó correctamente.");
    }

    private void auditFailedLogin(Usuario user, String identifier, String expectedRole, String reason) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("identifier", identifier.toLowerCase(Locale.ROOT));
        details.put("expectedProfile", expectedRole);
        details.put("reason", reason);
        auditLogService.log(
                user != null ? user.getIdUsuario() : null,
                user != null ? user.getStoreId() : null,
                "LOGIN_FALLIDO",
                "USUARIO",
                user != null ? user.getIdUsuario() : null,
                details);
    }

    private String resolveExpectedRole(String rawProfile) {
        String normalized = rawProfile.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "TIENDA", "ADMIN_NEGOCIO" -> "ADMIN_NEGOCIO";
            case "CLIENTE" -> "CLIENTE";
            case "ADMIN", "ADMIN_SISTEMA" -> "ADMIN_SISTEMA";
            default -> throw new BusinessRuleViolationException(
                    "INVALID_PROFILE", "Perfil de inicio de sesión no reconocido: " + rawProfile);
        };
    }
}
