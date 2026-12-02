package com.credi.iam.application;

import com.credi.audit.AuditLogService;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.iam.application.dto.AccountProfileResponse;
import com.credi.iam.application.dto.DeactivationRequestPayload;
import com.credi.iam.application.dto.DeactivationRequestResponse;
import com.credi.iam.application.dto.UpdateAccountProfileRequest;
import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import com.credi.iam.domain.model.SolicitudCuenta;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.SolicitudCuentaRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.validation.InputValidation;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service providing authenticated self-service profile management,
 * personal data rights visibility, and debt-guarded account closure requests.
 */
@Service
public class AccountSelfService {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final int CLOSURE_SLA_HOURS = 24;
    private static final int TRACKING_SUFFIX_LENGTH = 8;
    private static final String TRACKING_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String SUPPORT_CHANNEL =
            "Mesa de ayuda Credi: soporte@credi.pe | Tel. +51 1 640-2026 "
                    + "| Verificacion presencial con DNI en tienda o administracion";
    private static final String DATA_RETENTION_NOTICE =
            "Conforme a la Ley N. 29733 (Proteccion de Datos Personales), puedes rectificar tus datos "
                    + "de contacto o solicitar la baja de tu cuenta. Los comprobantes de operaciones "
                    + "crediticias activas o recientes se conservan durante el plazo legal contable y tributario.";

    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;
    private final ClienteRepository clienteRepository;
    private final CondicionCrediticiaRepository condicionRepository;
    private final ClientBalanceService clientBalanceService;
    private final CorteRepository corteRepository;
    private final SolicitudCuentaRepository solicitudCuentaRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Constructs the authenticated account self-service application service.
     *
     * @param usuarioRepository user repository
     * @param tiendaRepository store repository
     * @param clienteRepository customer repository
     * @param condicionRepository active credit condition repository
     * @param clientBalanceService shared client debt calculation service
     * @param corteRepository billing cut-off repository
     * @param solicitudCuentaRepository trackable account request repository
     * @param auditLogService sanitized audit log service
     * @param clock deterministic application clock
     */
    public AccountSelfService(
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ClienteRepository clienteRepository,
            CondicionCrediticiaRepository condicionRepository,
            ClientBalanceService clientBalanceService,
            CorteRepository corteRepository,
            SolicitudCuentaRepository solicitudCuentaRepository,
            AuditLogService auditLogService,
            Clock clock) {
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.condicionRepository = Objects.requireNonNull(
                condicionRepository, "CondicionCrediticiaRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.corteRepository = Objects.requireNonNull(corteRepository, "CorteRepository must not be null.");
        this.solicitudCuentaRepository = Objects.requireNonNull(
                solicitudCuentaRepository, "SolicitudCuentaRepository must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Returns the authenticated user's profile, live pending credit obligations, and closure eligibility.
     *
     * @return current self-service account profile DTO
     * @throws ResourceNotFoundException if the authenticated user record is not found
     */
    @Transactional(readOnly = true)
    public AccountProfileResponse getMyProfile() {
        Usuario user = loadCurrentUser();
        return buildProfile(user);
    }

    /**
     * Updates the authenticated user's display name and bound customer or store contact details.
     *
     * @param request validated profile contact update payload
     * @return refreshed account profile DTO
     * @throws ResourceNotFoundException if the authenticated user record is not found
     */
    @Transactional
    public AccountProfileResponse updateMyProfile(UpdateAccountProfileRequest request) {
        Usuario user = loadCurrentUser();
        String trimmedFullName = InputValidation.requireValidPersonName(request.fullName(), "nombre completo");
        String trimmedPhone = InputValidation.requireValidPeruvianPhone(request.phone());
        String trimmedAddress = request.address().trim();

        user.setNombreCompleto(trimmedFullName);
        usuarioRepository.save(user);

        String role = user.getRol().getNombre();
        if ("CLIENTE".equals(role)) {
            clienteRepository.findByUserId(user.getIdUsuario()).ifPresent(cliente -> {
                cliente.setTelefono(trimmedPhone);
                cliente.setDireccion(trimmedAddress);
                clienteRepository.save(cliente);
            });
        } else if ("ADMIN_NEGOCIO".equals(role) && user.getStoreId() != null) {
            tiendaRepository.findById(user.getStoreId()).ifPresent(tienda -> {
                tienda.updateContactInfo(trimmedPhone, trimmedAddress);
                tiendaRepository.save(tienda);
            });
        }

        auditLogService.logCurrent(
                "ACTUALIZAR_PERFIL_PROPIO",
                "USUARIO",
                user.getIdUsuario(),
                Map.of(
                        "role", role,
                        "fullName", trimmedFullName));

        return buildProfile(user);
    }

    /**
     * Registers an account closure request if no pending financial obligations or admin constraints block it.
     *
     * @param request validated closure reason payload
     * @return tracking code and confirmation metadata
     * @throws ResourceNotFoundException if the authenticated user record is not found
     * @throws BusinessRuleViolationException if obligations block closure or a closure request is already pending
     */
    @Transactional
    public DeactivationRequestResponse requestAccountClosure(DeactivationRequestPayload request) {
        Usuario user = loadCurrentUser();
        AccountProfileResponse profile = buildProfile(user);

        if (!profile.canRequestClosure()) {
            throw new BusinessRuleViolationException(
                    "PENDING_OBLIGATIONS_BLOCK_CLOSURE",
                    profile.blockingReason());
        }
        if (profile.activeClosureTrackingCode() != null) {
            throw new BusinessRuleViolationException(
                    "CLOSURE_REQUEST_ALREADY_PENDING",
                    "Ya existe una solicitud de baja pendiente con codigo "
                            + profile.activeClosureTrackingCode() + ".");
        }

        String trackingCode = generateClosureTrackingCode();
        SolicitudCuenta solicitud = new SolicitudCuenta(
                trackingCode,
                AccountRequestType.BAJA_CUENTA,
                user.getCorreo(),
                user.getIdUsuario(),
                user.getStoreId(),
                request.reason().trim(),
                profile.pendingObligationsAmount(),
                SUPPORT_CHANNEL,
                CLOSURE_SLA_HOURS,
                LocalDateTime.now(clock));
        SolicitudCuenta saved = solicitudCuentaRepository.save(solicitud);

        auditLogService.logCurrent(
                "SOLICITAR_BAJA_CUENTA",
                "SOLICITUD_CUENTA",
                saved.getIdSolicitudCuenta(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "role", user.getRol().getNombre(),
                        "pendingObligations", profile.pendingObligationsAmount().toPlainString()));

        return new DeactivationRequestResponse(
                saved.getCodigoSeguimiento(),
                saved.getEstado(),
                CLOSURE_SLA_HOURS,
                "Solicitud de baja registrada correctamente.");
    }

    private Usuario loadCurrentUser() {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        return usuarioRepository.findById(principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Usuario autenticado no encontrado."));
    }

    private AccountProfileResponse buildProfile(Usuario user) {
        String role = user.getRol().getNombre();
        Tienda tienda = user.getStoreId() != null
                ? tiendaRepository.findById(user.getStoreId()).orElse(null)
                : null;
        Cliente cliente = "CLIENTE".equals(role)
                ? clienteRepository.findByUserId(user.getIdUsuario()).orElse(null)
                : null;

        String phone = resolvePhone(role, cliente, tienda);
        String address = resolveAddress(role, cliente, tienda);
        String storeName = tienda != null ? tienda.getNombreComercial() : null;
        String documentNumber = resolveDocumentNumber(role, cliente, tienda);

        ObligationAssessment assessment = assessObligations(role, user, cliente);

        String activeClosureCode = solicitudCuentaRepository
                .findFirstByUserIdAndTipoAndEstadoOrderByCreatedAtDesc(
                        user.getIdUsuario(),
                        AccountRequestType.BAJA_CUENTA,
                        AccountRequestStatus.PENDIENTE)
                .map(SolicitudCuenta::getCodigoSeguimiento)
                .orElse(null);

        return new AccountProfileResponse(
                user.getIdUsuario(),
                role,
                user.getCorreo(),
                user.getNombreCompleto(),
                user.getCorreo(),
                phone,
                address,
                storeName,
                documentNumber,
                assessment.amount(),
                assessment.currency(),
                assessment.canClose(),
                assessment.blockingReason(),
                activeClosureCode,
                DATA_RETENTION_NOTICE);
    }

    private ObligationAssessment assessObligations(String role, Usuario user, Cliente cliente) {
        if ("CLIENTE".equals(role)) {
            BigDecimal debt = ZERO_MONEY;
            String currency = "PEN";
            if (cliente != null) {
                CondicionCrediticia cond = condicionRepository
                        .findByClienteIdClienteAndVigenteHastaIsNull(cliente.getIdCliente())
                        .orElse(null);
                if (cond != null) {
                    currency = cond.getMoneda().name();
                    debt = clientBalanceService.computeExposure(cliente, cond)
                            .currentDebt()
                            .setScale(2, RoundingMode.HALF_UP);
                }
            }
            if (debt.compareTo(BigDecimal.ZERO) > 0) {
                String symbol = formatCurrencySymbol(currency);
                return new ObligationAssessment(
                        debt,
                        currency,
                        false,
                        "Tienes obligaciones crediticias pendientes por " + symbol + " " + debt.toPlainString()
                                + ". Liquida tus cortes y cuotas vigentes antes de solicitar la baja.");
            }
            return new ObligationAssessment(ZERO_MONEY, currency, true, null);
        }

        if ("ADMIN_NEGOCIO".equals(role)) {
            BigDecimal storeObligations = ZERO_MONEY;
            String currency = "PEN";
            if (user.getStoreId() != null) {
                List<Cliente> storeClients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(user.getStoreId());
                for (Cliente c : storeClients) {
                    CondicionCrediticia cond = condicionRepository
                            .findByClienteIdClienteAndVigenteHastaIsNull(c.getIdCliente())
                            .orElse(null);
                    if (cond != null) {
                        currency = cond.getMoneda().name();
                        storeObligations = storeObligations.add(
                                clientBalanceService.computeExposure(c, cond).currentDebt());
                    } else {
                        List<Corte> unpaid = corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(c.getIdCliente());
                        for (Corte corte : unpaid) {
                            if (corte.getEstado() != CutoffStatus.PAGADO) {
                                storeObligations = storeObligations.add(corte.getTotalCorte());
                            }
                        }
                    }
                }
                storeObligations = storeObligations.setScale(2, RoundingMode.HALF_UP);
            }
            if (storeObligations.compareTo(BigDecimal.ZERO) > 0) {
                String symbol = formatCurrencySymbol(currency);
                return new ObligationAssessment(
                        storeObligations,
                        currency,
                        false,
                        "Tu comercio registra cartera activa o cortes pendientes por "
                                + symbol + " " + storeObligations.toPlainString()
                                + ". Regulariza la cartera antes de solicitar la baja.");
            }
            return new ObligationAssessment(ZERO_MONEY, currency, true, null);
        }

        boolean soleAdmin = usuarioRepository.countByRolNombreAndEstado("ADMIN_SISTEMA", UserStatus.ACTIVO) <= 1;
        if (soleAdmin) {
            return new ObligationAssessment(
                    ZERO_MONEY,
                    "PEN",
                    false,
                    "Cuenta principal de administracion del sistema: "
                            + "debe permanecer al menos un administrador activo.");
        }
        return new ObligationAssessment(ZERO_MONEY, "PEN", true, null);
    }

    private String resolvePhone(String role, Cliente cliente, Tienda tienda) {
        if ("CLIENTE".equals(role) && cliente != null) {
            return cliente.getTelefono();
        }
        if ("ADMIN_NEGOCIO".equals(role) && tienda != null) {
            return tienda.getTelefono();
        }
        return null;
    }

    private String resolveAddress(String role, Cliente cliente, Tienda tienda) {
        if ("CLIENTE".equals(role) && cliente != null) {
            return cliente.getDireccion();
        }
        if ("ADMIN_NEGOCIO".equals(role) && tienda != null) {
            return tienda.getDireccion();
        }
        return null;
    }

    private String resolveDocumentNumber(String role, Cliente cliente, Tienda tienda) {
        if ("CLIENTE".equals(role) && cliente != null) {
            return cliente.getNumeroDocumento();
        }
        if ("ADMIN_NEGOCIO".equals(role) && tienda != null) {
            return tienda.getRuc();
        }
        return null;
    }

    private String formatCurrencySymbol(String currency) {
        return "USD".equals(currency) ? "US$" : "S/";
    }

    private String generateClosureTrackingCode() {
        String prefix = "SOL-" + LocalDate.now(clock).getYear() + "-";
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder suffix = new StringBuilder(TRACKING_SUFFIX_LENGTH);
            for (int i = 0; i < TRACKING_SUFFIX_LENGTH; i++) {
                suffix.append(TRACKING_ALPHABET.charAt(random.nextInt(TRACKING_ALPHABET.length())));
            }
            String candidate = prefix + suffix;
            if (!solicitudCuentaRepository.existsByCodigoSeguimientoIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, TRACKING_SUFFIX_LENGTH)
                .toUpperCase(Locale.ROOT);
    }

    private record ObligationAssessment(
            BigDecimal amount,
            String currency,
            boolean canClose,
            String blockingReason) {
    }
}
