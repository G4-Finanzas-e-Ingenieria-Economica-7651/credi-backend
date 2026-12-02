package com.credi.store.application;

import com.credi.audit.AuditLogService;
import com.credi.iam.application.dto.AdminUserSummaryResponse;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.RolRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.PasswordGenerator;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.validation.InputValidation;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.StoreListResponse;
import com.credi.store.application.dto.StoreSummaryResponse;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service managing affiliated retail store tenants and their primary administrator accounts.
 */
@Service
public class AdminStoreService {

    private final TiendaRepository tiendaRepository;
    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordGenerator passwordGenerator;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the store administration service.
     *
     * @param tiendaRepository store tenant repository
     * @param usuarioRepository user repository
     * @param rolRepository role lookup repository
     * @param passwordEncoder BCrypt password encoder
     * @param passwordGenerator secure temporary password generator
     * @param auditLogService sanitized audit service
     * @param clock deterministic application clock
     */
    public AdminStoreService(
            TiendaRepository tiendaRepository,
            UsuarioRepository usuarioRepository,
            RolRepository rolRepository,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator,
            AuditLogService auditLogService,
            Clock clock) {
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.rolRepository = Objects.requireNonNull(rolRepository, "RolRepository must not be null.");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "PasswordEncoder must not be null.");
        this.passwordGenerator = Objects.requireNonNull(passwordGenerator, "PasswordGenerator must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Lists stores matching optional status and search filters along with global active/inactive totals.
     *
     * @param status optional store affiliation status filter
     * @param search optional search string matching RUC, commercial name, legal name, or business line
     * @return store list response with active and inactive totals
     */
    @Transactional(readOnly = true)
    public StoreListResponse listStores(StoreStatus status, String search) {
        long activeCount = tiendaRepository.countByEstado(StoreStatus.ACTIVA);
        long inactiveCount = tiendaRepository.countByEstado(StoreStatus.INACTIVA);

        Map<UUID, String> adminEmailsByStore = new HashMap<>();
        for (Usuario user : usuarioRepository.findAllByOrderByCreatedAtDesc()) {
            if (user.getStoreId() != null && "ADMIN_NEGOCIO".equals(user.getRol().getNombre())) {
                adminEmailsByStore.putIfAbsent(user.getStoreId(), user.getCorreo());
            }
        }

        String normalizedSearch = search != null && !search.isBlank()
                ? search.trim().toLowerCase(Locale.ROOT)
                : null;

        List<StoreSummaryResponse> items = tiendaRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(store -> status == null || store.getEstado() == status)
                .filter(store -> normalizedSearch == null
                        || store.getRuc().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || store.getNombreComercial().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || store.getRazonSocial().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || store.getGiro().toLowerCase(Locale.ROOT).contains(normalizedSearch))
                .map(store -> toSummary(store, adminEmailsByStore.get(store.getIdTienda())))
                .toList();

        return new StoreListResponse(items, activeCount, inactiveCount);
    }

    /**
     * Registers a new store tenant and provisions its primary {@code ADMIN_NEGOCIO} user account.
     *
     * @param request validated store onboarding payload
     * @return created store, admin user summary, and one-time temporary password
     * @throws BusinessRuleViolationException if the RUC or admin email is already registered or names are missing
     */
    @Transactional
    public CreateStoreResponse createStore(CreateStoreRequest request) {
        String phone = InputValidation.requireValidPeruvianPhone(request.phone());
        String ruc = request.ruc().trim();
        if (tiendaRepository.existsByRuc(ruc)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_RUC", "Ya existe una tienda registrada con el RUC " + ruc + ".");
        }

        String adminEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);
        if (usuarioRepository.existsByCorreoIgnoreCase(adminEmail)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_ADMIN_EMAIL",
                    "El correo del administrador (" + adminEmail + ") ya se encuentra en uso.");
        }

        String commercialName = firstNonBlank(request.commercialName(), request.businessName());
        String businessName = firstNonBlank(request.businessName(), request.commercialName());
        if (commercialName == null || businessName == null) {
            throw new BusinessRuleViolationException(
                    "STORE_NAME_REQUIRED",
                    "Debe proporcionar la razón social o el nombre comercial de la tienda.");
        }

        String rawAdminFullName = InputValidation.trimToNull(request.adminFullName());
        String adminFullName = rawAdminFullName != null
                ? InputValidation.requireValidPersonName(rawAdminFullName, "nombre del administrador")
                : "Administrador " + commercialName;

        Rol storeAdminRole = rolRepository.findByNombre("ADMIN_NEGOCIO")
                .orElseThrow(() -> new IllegalStateException("Role ADMIN_NEGOCIO is not seeded."));

        LocalDateTime now = LocalDateTime.now(clock);
        Tienda tienda = new Tienda(
                ruc,
                businessName,
                commercialName,
                request.businessLine().trim(),
                request.address().trim(),
                phone,
                StoreStatus.ACTIVA,
                now);
        Tienda savedStore = tiendaRepository.save(tienda);

        String temporaryPassword = passwordGenerator.generateTemporaryPassword();

        Usuario adminUser = new Usuario(
                storeAdminRole,
                savedStore.getIdTienda(),
                adminEmail,
                adminFullName,
                passwordEncoder.encode(temporaryPassword),
                UserStatus.ACTIVO,
                now);
        adminUser.setMustChangePassword(true);
        Usuario savedAdmin = usuarioRepository.save(adminUser);

        auditLogService.logCurrent(
                "CREAR_TIENDA",
                "TIENDA",
                savedStore.getIdTienda(),
                Map.of(
                        "ruc", savedStore.getRuc(),
                        "nombre", savedStore.getNombreComercial(),
                        "adminEmail", savedAdmin.getCorreo()));

        StoreSummaryResponse storeDto = toSummary(savedStore, savedAdmin.getCorreo());
        AdminUserSummaryResponse adminDto = new AdminUserSummaryResponse(
                savedAdmin.getIdUsuario(),
                storeAdminRole.getNombre(),
                savedStore.getIdTienda(),
                savedStore.getNombreComercial(),
                savedAdmin.getCorreo(),
                savedAdmin.getNombreCompleto(),
                savedAdmin.getEstado(),
                savedAdmin.getCreatedAt());

        return new CreateStoreResponse(storeDto, adminDto, temporaryPassword);
    }

    /**
     * Updates a store's operational status to {@code ACTIVA} or {@code INACTIVA}.
     *
     * @param storeId target store UUID
     * @param targetStatus requested operational status
     * @return updated store summary DTO
     * @throws ResourceNotFoundException if the store does not exist
     */
    @Transactional
    public StoreSummaryResponse updateStoreStatus(UUID storeId, StoreStatus targetStatus) {
        Tienda tienda = tiendaRepository.findById(storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Tienda no encontrada."));

        List<Usuario> storeAdmins = usuarioRepository.findByStoreIdAndRolNombreOrderByCreatedAtAsc(
                storeId, "ADMIN_NEGOCIO");

        if (targetStatus == StoreStatus.INACTIVA) {
            LocalDate deactivationDate = LocalDate.now(clock);
            tienda.deactivate(deactivationDate);
            for (Usuario admin : storeAdmins) {
                if (admin.getEstado() == UserStatus.ACTIVO) {
                    admin.setEstado(UserStatus.INACTIVO);
                    usuarioRepository.save(admin);
                }
            }
            auditLogService.logCurrent(
                    "BAJA_TIENDA",
                    "TIENDA",
                    tienda.getIdTienda(),
                    Map.of("ruc", tienda.getRuc(), "fechaBaja", deactivationDate.toString()));
        } else {
            tienda.reactivate();
            for (Usuario admin : storeAdmins) {
                if (admin.getEstado() == UserStatus.INACTIVO) {
                    admin.setEstado(UserStatus.ACTIVO);
                    usuarioRepository.save(admin);
                }
            }
            auditLogService.logCurrent(
                    "REACTIVAR_TIENDA",
                    "TIENDA",
                    tienda.getIdTienda(),
                    Map.of("ruc", tienda.getRuc()));
        }

        Tienda saved = tiendaRepository.save(tienda);
        String primaryAdminEmail = storeAdmins.isEmpty() ? null : storeAdmins.get(0).getCorreo();
        return toSummary(saved, primaryAdminEmail);
    }

    private StoreSummaryResponse toSummary(Tienda tienda, String adminEmail) {
        return new StoreSummaryResponse(
                tienda.getIdTienda(),
                tienda.getRuc(),
                tienda.getRazonSocial(),
                tienda.getNombreComercial(),
                tienda.getGiro(),
                tienda.getDireccion(),
                tienda.getTelefono(),
                adminEmail,
                tienda.getEstado(),
                tienda.getFechaBaja(),
                tienda.getCreatedAt());
    }

    private String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return null;
    }
}
