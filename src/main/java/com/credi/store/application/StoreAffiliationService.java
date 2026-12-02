package com.credi.store.application;

import com.credi.audit.AuditLogService;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.validation.InputValidation;
import com.credi.store.application.dto.ApproveAffiliationResponse;
import com.credi.store.application.dto.CreateStoreAffiliationRequest;
import com.credi.store.application.dto.CreateStoreAffiliationResponse;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.RejectAffiliationRequest;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.VerifyAffiliationRequest;
import com.credi.store.domain.model.AffiliationStatus;
import com.credi.store.domain.model.SolicitudAfiliacionTienda;
import com.credi.store.domain.repository.SolicitudAfiliacionTiendaRepository;
import com.credi.store.domain.repository.TiendaRepository;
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
 * Application service orchestrating public store affiliation requests, contact verification,
 * status tracking, and System Administrator approval or rejection.
 */
@Service
public class StoreAffiliationService {

    private static final int DEFAULT_SLA_HOURS = 24;
    private static final int VERIFICATION_CODE_BOUND = 1_000_000;
    private static final int TRACKING_SUFFIX_LENGTH = 8;
    private static final String TRACKING_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private final SolicitudAfiliacionTiendaRepository affiliationRepository;
    private final TiendaRepository tiendaRepository;
    private final AdminStoreService adminStoreService;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * Constructs the store affiliation onboarding service.
     *
     * @param affiliationRepository affiliation request persistence repository
     * @param tiendaRepository store tenant repository for RUC uniqueness checks
     * @param adminStoreService store provisioning service used upon approval
     * @param auditLogService sanitized audit log service
     * @param clock deterministic application clock
     */
    public StoreAffiliationService(
            SolicitudAfiliacionTiendaRepository affiliationRepository,
            TiendaRepository tiendaRepository,
            AdminStoreService adminStoreService,
            AuditLogService auditLogService,
            Clock clock) {
        this.affiliationRepository = Objects.requireNonNull(
                affiliationRepository, "SolicitudAfiliacionTiendaRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.adminStoreService = Objects.requireNonNull(adminStoreService, "AdminStoreService must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Registers a new public store affiliation request after validating RUC uniqueness.
     *
     * @param request prospective store and owner payload
     * @return tracking code, initial status, and 6-digit demo verification code
     * @throws BusinessRuleViolationException if the RUC belongs to an existing store or pending request
     */
    @Transactional
    public CreateStoreAffiliationResponse submitAffiliation(CreateStoreAffiliationRequest request) {
        String phone = InputValidation.requireValidPeruvianPhone(request.phone());
        String ownerFullName = InputValidation.requireValidPersonName(
                request.ownerFullName(), "nombre completo del titular");
        String ruc = request.ruc().trim();
        boolean hasPending = affiliationRepository.existsByRucAndEstadoIn(
                ruc,
                List.of(AffiliationStatus.PENDIENTE_VERIFICACION, AffiliationStatus.PENDIENTE_REVISION));
        if (tiendaRepository.existsByRuc(ruc) || hasPending) {
            throw new BusinessRuleViolationException(
                    "RUC_ALREADY_REGISTERED",
                    "El RUC " + ruc + " ya se encuentra afiliado o tiene una solicitud en curso.");
        }

        String trackingCode = generateUniqueTrackingCode();
        String verificationCode = String.format(Locale.ROOT, "%06d", random.nextInt(VERIFICATION_CODE_BOUND));
        LocalDateTime now = LocalDateTime.now(clock);

        SolicitudAfiliacionTienda entity = new SolicitudAfiliacionTienda(
                trackingCode,
                ruc,
                request.legalName().trim(),
                request.commercialName().trim(),
                request.category().trim(),
                request.address().trim(),
                phone,
                ownerFullName,
                request.ownerDni().trim(),
                request.ownerEmail().trim().toLowerCase(Locale.ROOT),
                verificationCode,
                now);
        SolicitudAfiliacionTienda saved = affiliationRepository.save(entity);

        auditLogService.log(
                null,
                null,
                "SOLICITAR_AFILIACION_TIENDA",
                "SOLICITUD_AFILIACION_TIENDA",
                saved.getIdSolicitud(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "ruc", saved.getRuc(),
                        "commercialName", saved.getNombreComercial(),
                        "ownerEmail", saved.getCorreoTitular()));

        return new CreateStoreAffiliationResponse(
                saved.getCodigoSeguimiento(),
                saved.getEstado(),
                verificationCode,
                "Solicitud registrada. Ingresa el código de verificación de 6 dígitos para enviarla a revisión.",
                DEFAULT_SLA_HOURS,
                saved.getCreatedAt());
    }

    /**
     * Validates the 6-digit verification code and promotes the request to {@code PENDIENTE_REVISION}.
     *
     * @param trackingCode public tracking code
     * @param request 6-digit verification code payload
     * @return updated affiliation status view
     * @throws ResourceNotFoundException if the tracking code does not exist
     * @throws BusinessRuleViolationException if already resolved or code does not match
     */
    @Transactional
    public StoreAffiliationStatusResponse verifyAffiliation(String trackingCode, VerifyAffiliationRequest request) {
        SolicitudAfiliacionTienda solicitud = affiliationRepository
                .findByCodigoSeguimientoIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de afiliación no encontrada."));

        if (solicitud.getEstado() == AffiliationStatus.APROBADA
                || solicitud.getEstado() == AffiliationStatus.RECHAZADA) {
            throw new BusinessRuleViolationException(
                    "AFFILIATION_ALREADY_RESOLVED",
                    "Esta solicitud de afiliación ya fue resuelta.");
        }
        if (!solicitud.getCodigoVerificacion().equals(request.code().trim())) {
            throw new BusinessRuleViolationException(
                    "INVALID_VERIFICATION_CODE",
                    "El código de verificación ingresado no es válido.");
        }

        solicitud.markVerified();
        SolicitudAfiliacionTienda saved = affiliationRepository.save(solicitud);

        auditLogService.log(
                null,
                null,
                "VERIFICAR_AFILIACION_TIENDA",
                "SOLICITUD_AFILIACION_TIENDA",
                saved.getIdSolicitud(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "ruc", saved.getRuc()));

        return toStatusResponse(saved);
    }

    /**
     * Rotates the 6-digit verification code for an affiliation request still pending verification.
     *
     * @param trackingCode public tracking code
     * @return affiliation status response carrying the rotated {@code demoVerificationCode}
     * @throws ResourceNotFoundException if the tracking code does not exist
     * @throws BusinessRuleViolationException if the request is no longer in {@code PENDIENTE_VERIFICACION}
     */
    @Transactional
    public StoreAffiliationStatusResponse resendVerificationCode(String trackingCode) {
        SolicitudAfiliacionTienda solicitud = affiliationRepository
                .findByCodigoSeguimientoIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de afiliación no encontrada."));

        if (solicitud.getEstado() != AffiliationStatus.PENDIENTE_VERIFICACION) {
            throw new BusinessRuleViolationException(
                    "AFFILIATION_NOT_PENDING_VERIFICATION",
                    "Solo se puede reenviar el código de verificación mientras la solicitud esté pendiente.");
        }

        String rotatedCode = String.format(Locale.ROOT, "%06d", random.nextInt(VERIFICATION_CODE_BOUND));
        solicitud.rotateVerificationCode(rotatedCode);
        SolicitudAfiliacionTienda saved = affiliationRepository.save(solicitud);

        auditLogService.log(
                null,
                null,
                "REENVIAR_CODIGO_AFILIACION",
                "SOLICITUD_AFILIACION_TIENDA",
                saved.getIdSolicitud(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "ruc", saved.getRuc()));

        return new StoreAffiliationStatusResponse(
                saved.getIdSolicitud(),
                saved.getCodigoSeguimiento(),
                saved.getNombreComercial(),
                saved.getRazonSocial(),
                saved.getRuc(),
                saved.getRubro(),
                saved.getDireccion(),
                saved.getTelefono(),
                saved.getNombreTitular(),
                saved.getCorreoTitular(),
                saved.getEstado(),
                saved.isVerificado(),
                saved.getMotivoResolucion(),
                DEFAULT_SLA_HOURS,
                saved.getCreatedAt(),
                saved.getResolvedAt(),
                saved.getIdTiendaCreada(),
                rotatedCode,
                "Nuevo código de verificación generado.");
    }

    /**
     * Retrieves the public tracking status of a store affiliation request.
     *
     * @param trackingCode public tracking code
     * @return affiliation status summary without verification secrets
     * @throws ResourceNotFoundException if the tracking code does not exist
     */
    @Transactional(readOnly = true)
    public StoreAffiliationStatusResponse getAffiliationStatus(String trackingCode) {
        SolicitudAfiliacionTienda solicitud = affiliationRepository
                .findByCodigoSeguimientoIgnoreCase(trackingCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de afiliación no encontrada."));
        return toStatusResponse(solicitud);
    }

    /**
     * Lists all store affiliation requests for administrative review ordered newest first.
     *
     * @return ordered list of affiliation requests
     */
    @Transactional(readOnly = true)
    public List<StoreAffiliationStatusResponse> listAffiliations() {
        return affiliationRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toStatusResponse)
                .toList();
    }

    /**
     * Approves a verified affiliation request, provisions the store and admin account, and links them.
     *
     * @param id affiliation request UUID
     * @return approval summary including generated store ID and one-time temporary password
     * @throws ResourceNotFoundException if the affiliation request does not exist
     * @throws BusinessRuleViolationException if not verified or not in {@code PENDIENTE_REVISION} state
     */
    @Transactional
    public ApproveAffiliationResponse approveAffiliation(UUID id) {
        SolicitudAfiliacionTienda solicitud = affiliationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de afiliación no encontrada."));

        if (!solicitud.isVerificado() || solicitud.getEstado() != AffiliationStatus.PENDIENTE_REVISION) {
            throw new BusinessRuleViolationException(
                    "AFFILIATION_NOT_READY_FOR_APPROVAL",
                    "Solo se pueden aprobar solicitudes verificadas en estado PENDIENTE_REVISION.");
        }

        CreateStoreResponse created = adminStoreService.createStore(new CreateStoreRequest(
                solicitud.getRuc(),
                solicitud.getRazonSocial(),
                solicitud.getNombreComercial(),
                solicitud.getRubro(),
                solicitud.getDireccion(),
                solicitud.getTelefono(),
                solicitud.getCorreoTitular(),
                solicitud.getNombreTitular()));

        solicitud.approve(created.store().id(), LocalDateTime.now(clock));
        SolicitudAfiliacionTienda saved = affiliationRepository.save(solicitud);

        auditLogService.logCurrent(
                "APROBAR_AFILIACION_TIENDA",
                "SOLICITUD_AFILIACION_TIENDA",
                saved.getIdSolicitud(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "storeId", created.store().id().toString(),
                        "adminEmail", created.adminUser().email()));

        return new ApproveAffiliationResponse(
                saved.getIdSolicitud(),
                saved.getCodigoSeguimiento(),
                created.store().id(),
                created.store().commercialName(),
                created.adminUser().email(),
                created.temporaryPassword(),
                saved.getEstado());
    }

    /**
     * Rejects a pending store affiliation request with a documented resolution reason.
     *
     * @param id affiliation request UUID
     * @param request rejection reason payload
     * @return updated affiliation status summary
     * @throws ResourceNotFoundException if the affiliation request does not exist
     * @throws BusinessRuleViolationException if the request was already approved or rejected
     */
    @Transactional
    public StoreAffiliationStatusResponse rejectAffiliation(UUID id, RejectAffiliationRequest request) {
        SolicitudAfiliacionTienda solicitud = affiliationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitud de afiliación no encontrada."));

        if (solicitud.getEstado() == AffiliationStatus.APROBADA
                || solicitud.getEstado() == AffiliationStatus.RECHAZADA) {
            throw new BusinessRuleViolationException(
                    "AFFILIATION_ALREADY_RESOLVED",
                    "La solicitud de afiliación ya fue resuelta.");
        }

        solicitud.reject(request.reason().trim(), LocalDateTime.now(clock));
        SolicitudAfiliacionTienda saved = affiliationRepository.save(solicitud);

        auditLogService.logCurrent(
                "RECHAZAR_AFILIACION_TIENDA",
                "SOLICITUD_AFILIACION_TIENDA",
                saved.getIdSolicitud(),
                Map.of(
                        "trackingCode", saved.getCodigoSeguimiento(),
                        "reason", saved.getMotivoResolucion()));

        return toStatusResponse(saved);
    }

    private String generateUniqueTrackingCode() {
        String prefix = "AFI-" + LocalDate.now(clock).getYear() + "-";
        for (int attempt = 0; attempt < 20; attempt++) {
            String candidate = prefix + randomCodeSuffix();
            if (!affiliationRepository.existsByCodigoSeguimientoIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, TRACKING_SUFFIX_LENGTH)
                .toUpperCase(Locale.ROOT);
    }

    private String randomCodeSuffix() {
        StringBuilder builder = new StringBuilder(TRACKING_SUFFIX_LENGTH);
        for (int i = 0; i < TRACKING_SUFFIX_LENGTH; i++) {
            builder.append(TRACKING_ALPHABET.charAt(random.nextInt(TRACKING_ALPHABET.length())));
        }
        return builder.toString();
    }

    private StoreAffiliationStatusResponse toStatusResponse(SolicitudAfiliacionTienda entity) {
        return new StoreAffiliationStatusResponse(
                entity.getIdSolicitud(),
                entity.getCodigoSeguimiento(),
                entity.getNombreComercial(),
                entity.getRazonSocial(),
                entity.getRuc(),
                entity.getRubro(),
                entity.getDireccion(),
                entity.getTelefono(),
                entity.getNombreTitular(),
                entity.getCorreoTitular(),
                entity.getEstado(),
                entity.isVerificado(),
                entity.getMotivoResolucion(),
                DEFAULT_SLA_HOURS,
                entity.getCreatedAt(),
                entity.getResolvedAt(),
                entity.getIdTiendaCreada());
    }
}
