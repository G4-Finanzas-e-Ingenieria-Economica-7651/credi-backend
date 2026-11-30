package com.credi.iam.application;

import com.credi.audit.AuditLogService;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.iam.application.dto.AdminAccountRequestResponse;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.application.dto.ResetPasswordResponse;
import com.credi.iam.application.dto.ResolveAccountRequestPayload;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.PasswordGenerator;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.infrastructure.config.ClockConfig;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service enabling System Administrators to inspect platform users,
 * update account statuses, and issue one-time temporary passwords.
 */
@Service
public class AdminUserService {

    private static final int DEFAULT_PAGE_SIZE = 30;
    private static final int MAX_PAGE_SIZE = 100;

    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordGenerator passwordGenerator;
    private final AuditLogService auditLogService;
    private final SolicitudCuentaRepository solicitudCuentaRepository;
    private final ClienteRepository clienteRepository;
    private final CondicionCrediticiaRepository condicionRepository;
    private final Clock clock;

    /**
     * Constructs the System Admin user and account request management service.
     *
     * @param usuarioRepository platform user repository
     * @param tiendaRepository store repository for resolving commercial store names
     * @param passwordEncoder BCrypt encoder for temporary password hashes
     * @param passwordGenerator secure temporary password generator
     * @param auditLogService sanitized audit service
     * @param solicitudCuentaRepository trackable account request repository
     * @param clienteRepository customer repository for request currency resolution
     * @param condicionRepository credit condition repository for request currency resolution
     * @param clock deterministic application clock
     */
    @Autowired
    public AdminUserService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator,
            AuditLogService auditLogService,
            SolicitudCuentaRepository solicitudCuentaRepository,
            ClienteRepository clienteRepository,
            CondicionCrediticiaRepository condicionRepository,
            Clock clock) {
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "PasswordEncoder must not be null.");
        this.passwordGenerator = Objects.requireNonNull(passwordGenerator, "PasswordGenerator must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.solicitudCuentaRepository = solicitudCuentaRepository;
        this.clienteRepository = clienteRepository;
        this.condicionRepository = condicionRepository;
        this.clock = clock != null ? clock : Clock.system(ClockConfig.LIMA_ZONE);
    }

    /**
     * Legacy constructor preserving compatibility with existing unit tests.
     *
     * @param usuarioRepository platform user repository
     * @param tiendaRepository store repository for resolving commercial store names
     * @param passwordEncoder BCrypt encoder for temporary password hashes
     * @param passwordGenerator secure temporary password generator
     * @param auditLogService sanitized audit service
     * @param solicitudCuentaRepository trackable account request repository
     * @param clock deterministic application clock
     */
    public AdminUserService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator,
            AuditLogService auditLogService,
            SolicitudCuentaRepository solicitudCuentaRepository,
            Clock clock) {
        this(
                usuarioRepository,
                tiendaRepository,
                passwordEncoder,
                passwordGenerator,
                auditLogService,
                solicitudCuentaRepository,
                null,
                null,
                clock);
    }

    /**
     * Legacy constructor preserving compatibility with existing unit tests.
     *
     * @param usuarioRepository platform user repository
     * @param tiendaRepository store repository for resolving commercial store names
     * @param passwordEncoder BCrypt encoder for temporary password hashes
     * @param passwordGenerator secure temporary password generator
     * @param auditLogService sanitized audit service
     */
    public AdminUserService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator,
            AuditLogService auditLogService) {
        this(
                usuarioRepository,
                tiendaRepository,
                passwordEncoder,
                passwordGenerator,
                auditLogService,
                null,
                Clock.system(ClockConfig.LIMA_ZONE));
    }

    /**
     * Lists platform user accounts matching optional role, status, and search filters.
     *
     * @param role optional exact role filter
     * @param status optional user status filter
     * @param search optional case-insensitive search string matching email, name, or store name
     * @return filtered list of user summaries ordered newest first
     */
    @Transactional(readOnly = true)
    public List<AdminUserSummaryResponse> listUsers(String role, UserStatus status, String search) {
        Map<UUID, String> storeNames = tiendaRepository.findAll().stream()
                .collect(Collectors.toMap(Tienda::getIdTienda, Tienda::getNombreComercial));

        String normalizedRole = role != null && !role.isBlank() ? role.trim().toUpperCase(Locale.ROOT) : null;
        String normalizedSearch = search != null && !search.isBlank() ? search.trim().toLowerCase(Locale.ROOT) : null;

        return usuarioRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(u -> normalizedRole == null || u.getRol().getNombre().equals(normalizedRole))
                .filter(u -> status == null || u.getEstado() == status)
                .map(u -> toSummary(u, u.getStoreId() != null ? storeNames.get(u.getStoreId()) : null))
                .filter(dto -> normalizedSearch == null
                        || dto.email().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || dto.fullName().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || (dto.storeName() != null
                        && dto.storeName().toLowerCase(Locale.ROOT).contains(normalizedSearch)))
                .toList();
    }

    /**
     * Lists platform user accounts with optional filters and zero-based page slicing.
     *
     * @param role optional exact role filter
     * @param status optional user status filter
     * @param search optional case-insensitive search string
     * @param page zero-based page index (clamped to {@code >= 0})
     * @param size page size (clamped to {@code 1..100}, default 30 when {@code <= 0})
     * @return sliced user page result with pagination totals
     */
    @Transactional(readOnly = true)
    public PagedUsersResult listUsers(String role, UserStatus status, String search, int page, int size) {
        List<AdminUserSummaryResponse> all = listUsers(role, status, search);
        int safePage = Math.max(0, page);
        int requestedSize = size <= 0 ? DEFAULT_PAGE_SIZE : size;
        int safeSize = Math.min(MAX_PAGE_SIZE, requestedSize);
        long totalCount = all.size();
        int totalPages = totalCount == 0 ? 0 : (int) Math.ceil((double) totalCount / safeSize);
        int fromIndex = safePage * safeSize;
        List<AdminUserSummaryResponse> slice = fromIndex >= all.size()
                ? List.of()
                : all.subList(fromIndex, Math.min(fromIndex + safeSize, all.size()));
        return new PagedUsersResult(slice, totalCount, safePage, safeSize, totalPages);
    }

    /**
     * Updates a user's operational status while preventing self-lockout of system administrators.
     *
     * @param userId target user UUID
     * @param targetStatus requested operational status
     * @return updated user summary DTO
     * @throws ResourceNotFoundException if the user does not exist
     * @throws BusinessRuleViolationException if deactivating oneself or the last active system admin
     */
    @Transactional
    public AdminUserSummaryResponse updateUserStatus(UUID userId, UserStatus targetStatus) {
        Usuario user = usuarioRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado."));

        AuthenticatedPrincipal actor = TenantContext.getCurrentPrincipal();
        if (actor.userId().equals(userId) && targetStatus != UserStatus.ACTIVO) {
            throw new BusinessRuleViolationException(
                    "SELF_LOCKOUT_FORBIDDEN",
                    "No puedes bloquear ni desactivar tu propia cuenta de administrador.");
        }
        if ("ADMIN_SISTEMA".equals(user.getRol().getNombre())
                && user.getEstado() == UserStatus.ACTIVO
                && targetStatus != UserStatus.ACTIVO
                && usuarioRepository.countByRolNombreAndEstado("ADMIN_SISTEMA", UserStatus.ACTIVO) <= 1) {
            throw new BusinessRuleViolationException(
                    "LAST_SYSTEM_ADMIN",
                    "Debe permanecer al menos un administrador del sistema activo.");
        }

        UserStatus previousStatus = user.getEstado();
        user.setEstado(targetStatus);
        Usuario saved = usuarioRepository.save(user);

        auditLogService.logCurrent(
                "ACTUALIZAR_ESTADO_USUARIO",
                "USUARIO",
                saved.getIdUsuario(),
                Map.of(
                        "correo", saved.getCorreo(),
                        "estadoAnterior", previousStatus.name(),
                        "estadoNuevo", targetStatus.name()));

        String storeName = saved.getStoreId() != null
                ? tiendaRepository.findById(saved.getStoreId()).map(Tienda::getNombreComercial).orElse(null)
                : null;
        return toSummary(saved, storeName);
    }

    /**
     * Issues a new policy-compliant temporary password for a user and persists its BCrypt hash.
     *
     * @param userId target user UUID
     * @return response containing the one-time plaintext temporary password
     * @throws ResourceNotFoundException if the user does not exist
     */
    @Transactional
    public ResetPasswordResponse resetPassword(UUID userId) {
        Usuario user = usuarioRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado."));

        String temporaryPassword = passwordGenerator.generateTemporaryPassword();
        user.setPasswordHash(passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        usuarioRepository.save(user);

        auditLogService.logCurrent(
                "RESETEAR_CLAVE_USUARIO",
                "USUARIO",
                user.getIdUsuario(),
                Map.of("correo", user.getCorreo(), "rol", user.getRol().getNombre()));

        if (solicitudCuentaRepository != null) {
            List<SolicitudCuenta> pendingRecoveries = solicitudCuentaRepository.findByUserIdAndTipoAndEstado(
                    user.getIdUsuario(), AccountRequestType.RECUPERACION_CLAVE, AccountRequestStatus.PENDIENTE);
            if (!pendingRecoveries.isEmpty()) {
                LocalDateTime resolvedAt = LocalDateTime.now(clock);
                for (SolicitudCuenta pending : pendingRecoveries) {
                    pending.resolve(
                            AccountRequestStatus.ATENDIDA,
                            "Clave temporal emitida por administracion.",
                            resolvedAt);
                }
                solicitudCuentaRepository.saveAll(pendingRecoveries);
            }
        }

        return new ResetPasswordResponse(temporaryPassword);
    }

    /**
     * Lists all trackable password recovery and account closure requests ordered newest first.
     *
     * @return list of administrative account request views
     */
    @Transactional(readOnly = true)
    public List<AdminAccountRequestResponse> listAccountRequests() {
        return listAccountRequests(null, null);
    }

    /**
     * Lists trackable password recovery and account closure requests matching optional filters.
     *
     * @param type optional request type filter
     * @param status optional request status filter
     * @return filtered list of administrative account request views ordered newest first
     */
    @Transactional(readOnly = true)
    public List<AdminAccountRequestResponse> listAccountRequests(
            AccountRequestType type,
            AccountRequestStatus status) {
        SolicitudCuentaRepository repo = Objects.requireNonNull(
                solicitudCuentaRepository, "SolicitudCuentaRepository must not be null.");
        Map<UUID, String> storeNames = tiendaRepository.findAll().stream()
                .collect(Collectors.toMap(Tienda::getIdTienda, Tienda::getNombreComercial));
        Map<UUID, String> userNames = usuarioRepository.findAll().stream()
                .collect(Collectors.toMap(Usuario::getIdUsuario, Usuario::getNombreCompleto));

        return repo.findAllByOrderByCreatedAtDesc().stream()
                .filter(req -> type == null || req.getTipo() == type)
                .filter(req -> status == null || req.getEstado() == status)
                .map(req -> toRequestResponse(req, userNames, storeNames))
                .toList();
    }

    /**
     * Resolves a pending password recovery or account closure request as {@code ATENDIDA} or {@code RECHAZADA}.
     *
     * @param requestId account request UUID
     * @param payload target resolution status and optional note
     * @return updated administrative account request view
     * @throws ResourceNotFoundException if the request does not exist
     * @throws BusinessRuleViolationException if status is invalid, already resolved, or closure violates admin rules
     */
    @Transactional
    public AdminAccountRequestResponse resolveAccountRequest(UUID requestId, ResolveAccountRequestPayload payload) {
        SolicitudCuentaRepository repo = Objects.requireNonNull(
                solicitudCuentaRepository, "SolicitudCuentaRepository must not be null.");
        if (payload.status() != AccountRequestStatus.ATENDIDA
                && payload.status() != AccountRequestStatus.RECHAZADA) {
            throw new BusinessRuleViolationException(
                    "INVALID_RESOLUTION_STATUS",
                    "La solicitud solo puede resolverse como ATENDIDA o RECHAZADA.");
        }

        SolicitudCuenta solicitud = repo.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de cuenta no encontrada."));

        if (solicitud.getEstado() != AccountRequestStatus.PENDIENTE) {
            throw new BusinessRuleViolationException(
                    "REQUEST_ALREADY_RESOLVED",
                    "La solicitud de cuenta ya fue resuelta.");
        }

        if (solicitud.getTipo() == AccountRequestType.BAJA_CUENTA
                && payload.status() == AccountRequestStatus.ATENDIDA
                && solicitud.getUserId() != null) {
            updateUserStatus(solicitud.getUserId(), UserStatus.INACTIVO);
        }

        String note = payload.resolutionNote() != null && !payload.resolutionNote().isBlank()
                ? payload.resolutionNote().trim()
                : (payload.status() == AccountRequestStatus.ATENDIDA
                        ? "Solicitud atendida por administracion."
                        : "Solicitud rechazada por administracion.");
        solicitud.resolve(payload.status(), note, LocalDateTime.now(clock));
        SolicitudCuenta saved = repo.save(solicitud);

        auditLogService.logCurrent(
                "RESOLVER_SOLICITUD_CUENTA",
                "SOLICITUD_CUENTA",
                saved.getIdSolicitudCuenta(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "type", saved.getTipo().name(),
                        "status", saved.getEstado().name()));

        Map<UUID, String> storeNames = tiendaRepository.findAll().stream()
                .collect(Collectors.toMap(Tienda::getIdTienda, Tienda::getNombreComercial));
        Map<UUID, String> userNames = usuarioRepository.findAll().stream()
                .collect(Collectors.toMap(Usuario::getIdUsuario, Usuario::getNombreCompleto));
        return toRequestResponse(saved, userNames, storeNames);
    }

    private AdminAccountRequestResponse toRequestResponse(
            SolicitudCuenta req,
            Map<UUID, String> userNames,
            Map<UUID, String> storeNames) {
        String userFullName = req.getUserId() != null ? userNames.get(req.getUserId()) : null;
        String storeName = req.getStoreId() != null ? storeNames.get(req.getStoreId()) : null;
        String currency = resolveCurrency(req);
        return new AdminAccountRequestResponse(
                req.getIdSolicitudCuenta(),
                req.getCodigoSeguimiento(),
                req.getTipo(),
                req.getIdentificador(),
                req.getUserId(),
                userFullName,
                req.getStoreId(),
                storeName,
                req.getMotivo(),
                req.getDeudaPendiente(),
                req.getEstado(),
                req.getCanalContacto(),
                req.getPlazoHoras(),
                req.getNotaResolucion(),
                req.getCreatedAt(),
                req.getResolvedAt(),
                currency);
    }

    private String resolveCurrency(SolicitudCuenta req) {
        if (clienteRepository == null || condicionRepository == null) {
            return "PEN";
        }
        if (req.getUserId() != null) {
            Cliente client = clienteRepository.findByUserId(req.getUserId()).orElse(null);
            if (client != null) {
                CondicionCrediticia cond = condicionRepository
                        .findByClienteIdClienteAndVigenteHastaIsNull(client.getIdCliente())
                        .orElse(null);
                if (cond != null) {
                    return cond.getMoneda().name();
                }
            }
        }
        if (req.getStoreId() != null) {
            List<Cliente> storeClients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(req.getStoreId());
            for (Cliente client : storeClients) {
                CondicionCrediticia cond = condicionRepository
                        .findByClienteIdClienteAndVigenteHastaIsNull(client.getIdCliente())
                        .orElse(null);
                if (cond != null) {
                    return cond.getMoneda().name();
                }
            }
        }
        return "PEN";
    }

    private AdminUserSummaryResponse toSummary(Usuario user, String storeName) {
        return new AdminUserSummaryResponse(
                user.getIdUsuario(),
                user.getRol().getNombre(),
                user.getStoreId(),
                storeName,
                user.getCorreo(),
                user.getNombreCompleto(),
                user.getEstado(),
                user.getCreatedAt());
    }

    /**
     * Paginated slice of administrative user summaries with total counts.
     *
     * @param items page user summaries
     * @param totalCount total matching users before slicing
     * @param page zero-based current page index
     * @param size effective page size
     * @param totalPages total available pages
     */
    public record PagedUsersResult(
            List<AdminUserSummaryResponse> items,
            long totalCount,
            int page,
            int size,
            int totalPages) {
    }
}
