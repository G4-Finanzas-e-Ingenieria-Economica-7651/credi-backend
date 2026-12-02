package com.credi.credit.application;

import com.credi.audit.AuditLogService;
import com.credi.credit.application.dto.ClientDetailResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreateClientRequest;
import com.credi.credit.application.dto.CreateClientResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.application.dto.CreditConditionInputDto;
import com.credi.credit.application.dto.UpdateClientRequest;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.RolRepository;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.iam.infrastructure.security.PasswordGenerator;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.validation.InputValidation;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.application.RateCapService;
import com.credi.store.domain.model.RateKind;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service managing store-scoped credit customer onboarding, credit conditions
 * versioning, BCRP rate cap enforcement, and live credit exposure summaries.
 */
@Service
public class ClientCreditService {

    private static final int MIN_INSTALLMENTS = 1;
    private static final int MAX_INSTALLMENTS = 12;

    private final ClienteRepository clienteRepository;
    private final CondicionCrediticiaRepository condicionRepository;
    private final UsuarioRepository usuarioRepository;
    private final RolRepository rolRepository;
    private final TiendaRepository tiendaRepository;
    private final RateCapService rateCapService;
    private final FinancialEngine financialEngine;
    private final ClientBalanceService clientBalanceService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordGenerator passwordGenerator;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the customer credit management service.
     *
     * @param clienteRepository customer aggregate repository
     * @param condicionRepository versioned credit condition repository
     * @param usuarioRepository user repository for linked portal accounts
     * @param rolRepository role lookup repository
     * @param tiendaRepository store repository for store display names
     * @param rateCapService active BCRP rate cap query service
     * @param financialEngine pure domain financial calculation engine
     * @param clientBalanceService shared exposure computation helper
     * @param passwordEncoder BCrypt password encoder
     * @param passwordGenerator secure temporary password generator
     * @param auditLogService sanitized audit trail service
     * @param clock deterministic application clock
     */
    public ClientCreditService(
            ClienteRepository clienteRepository,
            CondicionCrediticiaRepository condicionRepository,
            UsuarioRepository usuarioRepository,
            RolRepository rolRepository,
            TiendaRepository tiendaRepository,
            RateCapService rateCapService,
            FinancialEngine financialEngine,
            ClientBalanceService clientBalanceService,
            PasswordEncoder passwordEncoder,
            PasswordGenerator passwordGenerator,
            AuditLogService auditLogService,
            Clock clock) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.condicionRepository = Objects.requireNonNull(
                condicionRepository, "CondicionCrediticiaRepository must not be null.");
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.rolRepository = Objects.requireNonNull(rolRepository, "RolRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.rateCapService = Objects.requireNonNull(rateCapService, "RateCapService must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.passwordEncoder = Objects.requireNonNull(passwordEncoder, "PasswordEncoder must not be null.");
        this.passwordGenerator = Objects.requireNonNull(passwordGenerator, "PasswordGenerator must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Lists credit customers belonging to the authenticated store tenant with live balances.
     *
     * @param search optional query matching code, document number, or customer name
     * @param status optional persisted customer status filter
     * @return filtered list of customer summaries
     */
    @Transactional(readOnly = true)
    public List<ClientSummaryResponse> listClients(String search, ClientStatus status) {
        UUID storeId = TenantContext.requireStoreId(null);
        List<Cliente> clients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId);

        Set<UUID> userIds = clients.stream()
                .map(Cliente::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> usernames = new HashMap<>();
        if (!userIds.isEmpty()) {
            usuarioRepository.findAllById(userIds)
                    .forEach(u -> usernames.put(u.getIdUsuario(), u.getCorreo()));
        }

        String normalizedSearch = search != null && !search.isBlank()
                ? search.trim().toLowerCase(Locale.ROOT)
                : null;

        return clients.stream()
                .filter(c -> status == null || c.getEstado() == status)
                .filter(c -> normalizedSearch == null
                        || c.getCodigoCliente().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || c.getNumeroDocumento().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || c.getNombreCompleto().toLowerCase(Locale.ROOT).contains(normalizedSearch))
                .map(c -> {
                    CondicionCrediticia cond = clientBalanceService.requireActiveCondition(c.getIdCliente());
                    ClientBalanceService.ClientExposureSnapshot exposure =
                            clientBalanceService.computeExposure(c, cond);
                    return clientBalanceService.toClientSummary(
                            c, cond, exposure, usernames.getOrDefault(c.getUserId(), ""));
                })
                .toList();
    }

    /**
     * Loads full customer credit details verifying strict store tenant ownership.
     *
     * @param clientId target customer UUID
     * @return detailed customer credit profile DTO
     * @throws ResourceNotFoundException if the customer does not exist
     */
    @Transactional(readOnly = true)
    public ClientDetailResponse getClient(UUID clientId) {
        Cliente cliente = loadOwnedClient(clientId);
        return toDetail(cliente);
    }

    /**
     * Registers a new store customer, issues portal credentials, validates BCRP caps and Law 27291
     * consent, and opens the initial active {@link CondicionCrediticia} version.
     *
     * @param request validated onboarding payload
     * @return created customer detail and one-time portal temporary password
     * @throws BusinessRuleViolationException if Law 27291 consent, uniqueness, or BCRP caps fail
     */
    @Transactional
    public CreateClientResponse createClient(CreateClientRequest request) {
        UUID storeId = TenantContext.requireStoreId(null);
        CreditConditionInputDto condInput = request.creditCondition();
        validateClientConditionRules(condInput);

        String docNumber = request.documentNumber() == null ? "" : request.documentNumber().trim();
        validateDocumentNumber(request.documentType(), docNumber);
        String firstName = InputValidation.requireValidPersonName(request.firstName(), "nombres");
        String lastName = InputValidation.requireValidPersonName(request.lastName(), "apellidos");
        String phone = InputValidation.requireValidPeruvianPhone(request.phone());
        String username = InputValidation.requireValidUsername(request.username()).toLowerCase(Locale.ROOT);

        if (clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                storeId, request.documentType(), docNumber)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_CLIENT_DOCUMENT",
                    "Ya existe un cliente registrado con " + request.documentType() + " " + docNumber + ".");
        }

        if (usuarioRepository.existsByCorreoIgnoreCase(username)) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_USERNAME",
                    "El usuario '" + username + "' ya se encuentra registrado en la plataforma.");
        }

        Rol clientRole = rolRepository.findByNombre("CLIENTE")
                .orElseThrow(() -> new IllegalStateException("Role CLIENTE is not seeded."));

        LocalDateTime now = LocalDateTime.now(clock);
        String temporaryPassword = passwordGenerator.generateTemporaryPassword();
        String fullName = firstName + " " + lastName;

        Usuario user = new Usuario(
                clientRole,
                storeId,
                username,
                fullName,
                passwordEncoder.encode(temporaryPassword),
                UserStatus.ACTIVO,
                now);
        user.setMustChangePassword(true);
        Usuario savedUser = usuarioRepository.save(user);

        String clientCode = nextClientCode(storeId);
        Cliente cliente = new Cliente(
                storeId,
                savedUser.getIdUsuario(),
                clientCode,
                request.documentType(),
                docNumber,
                firstName,
                lastName,
                phone,
                InputValidation.trimToNull(request.address()),
                ClientStatus.ACTIVO,
                now);
        Cliente savedClient = clienteRepository.save(cliente);

        CondicionCrediticia condition = buildConditionEntity(savedClient, condInput, now);
        condicionRepository.save(condition);

        auditLogService.logCurrent(
                "ACTIVAR_CREDITO",
                "CLIENTE",
                savedClient.getIdCliente(),
                Map.of(
                        "codigoCliente", savedClient.getCodigoCliente(),
                        "limite", condition.getLimiteCredito(),
                        "moneda", condition.getMoneda().name(),
                        "aceptaLey27291", condition.isAceptaLey27291()));

        return new CreateClientResponse(toDetail(savedClient, savedUser.getCorreo(), condition), temporaryPassword);
    }

    /**
     * Updates a customer's profile and creates a new {@link CondicionCrediticia} version when terms change.
     *
     * @param clientId target customer UUID
     * @param request updated profile and credit condition payload
     * @return updated detailed customer profile DTO
     * @throws ResourceNotFoundException if the customer does not exist
     * @throws BusinessRuleViolationException if Law 27291 consent or BCRP rate caps fail
     */
    @Transactional
    public ClientDetailResponse updateClient(UUID clientId, UpdateClientRequest request) {
        Cliente cliente = loadOwnedClient(clientId);
        CreditConditionInputDto condInput = request.creditCondition();
        validateClientConditionRules(condInput);

        String firstName = InputValidation.requireValidPersonName(request.firstName(), "nombres");
        String lastName = InputValidation.requireValidPersonName(request.lastName(), "apellidos");
        String phone = InputValidation.requireValidPeruvianPhone(request.phone());

        cliente.setNombres(firstName);
        cliente.setApellidos(lastName);
        cliente.setTelefono(phone);
        cliente.setDireccion(InputValidation.trimToNull(request.address()));
        Cliente savedClient = clienteRepository.save(cliente);

        if (savedClient.getUserId() != null) {
            usuarioRepository.findById(savedClient.getUserId()).ifPresent(user -> {
                user.setNombreCompleto(savedClient.getNombreCompleto());
                usuarioRepository.save(user);
            });
        }

        CondicionCrediticia current = clientBalanceService.requireActiveCondition(savedClient.getIdCliente());
        LocalDateTime now = LocalDateTime.now(clock);
        CondicionCrediticia activeCondition = current;

        if (hasConditionChanged(current, condInput)) {
            current.closeAt(now);
            condicionRepository.saveAndFlush(current);
            CondicionCrediticia replacement = buildConditionEntity(savedClient, condInput, now);
            activeCondition = condicionRepository.save(replacement);
        }
        clientBalanceService.invalidateExposureCache(savedClient.getIdCliente());

        auditLogService.logCurrent(
                "ACTUALIZAR_CREDITO",
                "CLIENTE",
                savedClient.getIdCliente(),
                Map.of(
                        "codigoCliente", savedClient.getCodigoCliente(),
                        "limite", activeCondition.getLimiteCredito(),
                        "moneda", activeCondition.getMoneda().name()));

        String username = resolveUsername(savedClient);
        return toDetail(savedClient, username, activeCondition);
    }

    /**
     * Updates the customer's credit standing ({@code ACTIVO}, {@code BLOQUEADO}, or {@code INACTIVO}).
     *
     * @param clientId target customer UUID
     * @param targetStatus target customer status
     * @return updated detailed customer profile DTO
     * @throws ResourceNotFoundException if the customer does not exist
     */
    @Transactional
    public ClientDetailResponse updateClientStatus(UUID clientId, ClientStatus targetStatus) {
        Cliente cliente = loadOwnedClient(clientId);
        cliente.setEstado(targetStatus);
        Cliente saved = clienteRepository.save(cliente);
        clientBalanceService.invalidateExposureCache(saved.getIdCliente());

        auditLogService.logCurrent(
                "CAMBIAR_ESTADO_CLIENTE",
                "CLIENTE",
                saved.getIdCliente(),
                Map.of("codigoCliente", saved.getCodigoCliente(), "estado", targetStatus.name()));

        return toDetail(saved);
    }

    private Cliente loadOwnedClient(UUID clientId) {
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());
        return cliente;
    }

    private void validateDocumentNumber(DocumentType documentType, String docNumber) {
        boolean valid = switch (documentType) {
            case DNI -> InputValidation.DNI_PATTERN.matcher(docNumber).matches();
            case CE -> InputValidation.CE_PATTERN.matcher(docNumber).matches();
            case OTRO -> InputValidation.OTHER_DOC_PATTERN.matcher(docNumber).matches();
        };
        if (!valid) {
            String message = switch (documentType) {
                case DNI -> "El DNI debe tener exactamente 8 dígitos numéricos.";
                case CE -> "El Carnet de Extranjería debe tener entre 9 y 12 caracteres alfanuméricos.";
                case OTRO -> "El documento debe tener entre 6 y 20 caracteres alfanuméricos o guiones.";
            };
            throw new BusinessRuleViolationException("INVALID_DOCUMENT_NUMBER", message);
        }
    }

    private void validateClientConditionRules(CreditConditionInputDto input) {
        if (input.maxInstallments() < MIN_INSTALLMENTS || input.maxInstallments() > MAX_INSTALLMENTS) {
            throw new BusinessRuleViolationException(
                    "INVALID_MAX_INSTALLMENTS",
                    "El plazo máximo debe estar entre 1 y 12 meses.");
        }
        if (!Boolean.TRUE.equals(input.acceptsLaw27291())) {
            throw new BusinessRuleViolationException(
                    "LAW_27291_REQUIRED",
                    "Es obligatorio registrar el consentimiento electrónico bajo la Ley 27291.");
        }
        if (input.moraRateType() == null || input.moraRatePeriod() == null || input.moraRateDecimal() == null) {
            throw new BusinessRuleViolationException(
                    "MORA_RATE_REQUIRED",
                    "Debe especificar el tipo, periodo y valor de la tasa moratoria.");
        }
        if (input.compRateType() == RateType.NOMINAL
                && (input.compCapDays() == null || input.compCapDays() <= 0)) {
            throw new BusinessRuleViolationException(
                    "COMP_CAP_DAYS_REQUIRED",
                    "Debe especificar los días de capitalización (> 0) para la tasa compensatoria nominal.");
        }
        if (input.moraRateType() == RateType.NOMINAL
                && (input.moraCapDays() == null || input.moraCapDays() <= 0)) {
            throw new BusinessRuleViolationException(
                    "MORA_CAP_DAYS_REQUIRED",
                    "Debe especificar los días de capitalización (> 0) para la tasa moratoria nominal.");
        }

        Integer compCap = input.compRateType() == RateType.NOMINAL ? input.compCapDays() : null;
        Integer moraCap = input.moraRateType() == RateType.NOMINAL ? input.moraCapDays() : null;

        InterestRate compRate = new InterestRate(
                input.compRateType(), input.compRatePeriod(), input.compRateDecimal(), compCap);
        InterestRate moraRate = new InterestRate(
                input.moraRateType(), input.moraRatePeriod(), input.moraRateDecimal(), moraCap);

        BigDecimal maxCompTea = rateCapService.getActiveMaxTea(input.currency(), RateKind.COMPENSATORIA);
        BigDecimal maxMoraTea = rateCapService.getActiveMaxTea(input.currency(), RateKind.MORATORIA);
        financialEngine.validateRateCaps(compRate, moraRate, maxCompTea, maxMoraTea);
    }

    private CondicionCrediticia buildConditionEntity(
            Cliente cliente,
            CreditConditionInputDto input,
            LocalDateTime effectiveFrom) {
        Short compCap = input.compRateType() == RateType.NOMINAL
                ? (short) (input.compCapDays() != null ? input.compCapDays() : 1)
                : null;
        Short moraCap = input.moraRateType() == RateType.NOMINAL
                ? (short) (input.moraCapDays() != null ? input.moraCapDays() : 1)
                : null;

        return new CondicionCrediticia(
                cliente,
                input.currency(),
                input.creditLimit().setScale(2, RoundingMode.HALF_UP),
                (short) input.maxInstallments(),
                (short) input.cutoffDay(),
                input.cutoffTime(),
                (short) input.paymentDay(),
                input.compRateType(),
                input.compRatePeriod(),
                input.compRateDecimal().setScale(10, RoundingMode.HALF_UP),
                compCap,
                input.moraRateType(),
                input.moraRatePeriod(),
                input.moraRateDecimal().setScale(10, RoundingMode.HALF_UP),
                moraCap,
                true,
                effectiveFrom);
    }

    private boolean hasConditionChanged(CondicionCrediticia current, CreditConditionInputDto input) {
        Short newCompCap = input.compRateType() == RateType.NOMINAL
                ? (short) (input.compCapDays() != null ? input.compCapDays() : 1)
                : null;
        Short newMoraCap = input.moraRateType() == RateType.NOMINAL
                ? (short) (input.moraCapDays() != null ? input.moraCapDays() : 1)
                : null;

        return current.getMoneda() != input.currency()
                || current.getLimiteCredito().compareTo(input.creditLimit().setScale(2, RoundingMode.HALF_UP)) != 0
                || current.getPlazoMaxMeses().intValue() != input.maxInstallments()
                || current.getDiaCorte().intValue() != input.cutoffDay()
                || !current.getHoraCorte().equals(input.cutoffTime())
                || current.getDiaPago().intValue() != input.paymentDay()
                || current.getTipoTasaComp() != input.compRateType()
                || current.getPeriodoTasaComp() != input.compRatePeriod()
                || current.getTasaComp().compareTo(input.compRateDecimal().setScale(10, RoundingMode.HALF_UP)) != 0
                || !Objects.equals(current.getCapitalizacionDiasComp(), newCompCap)
                || current.getTipoTasaMora() != input.moraRateType()
                || current.getPeriodoTasaMora() != input.moraRatePeriod()
                || current.getTasaMora().compareTo(input.moraRateDecimal().setScale(10, RoundingMode.HALF_UP)) != 0
                || !Objects.equals(current.getCapitalizacionDiasMora(), newMoraCap);
    }

    private String nextClientCode(UUID storeId) {
        long count = clienteRepository.countByStoreId(storeId);
        int sequence = (int) count + 1;
        String candidate = String.format("CLI-%03d", sequence);
        while (clienteRepository.existsByStoreIdAndCodigoCliente(storeId, candidate)) {
            sequence++;
            candidate = String.format("CLI-%03d", sequence);
        }
        return candidate;
    }

    private ClientDetailResponse toDetail(Cliente cliente) {
        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        return toDetail(cliente, resolveUsername(cliente), cond);
    }

    private ClientDetailResponse toDetail(Cliente cliente, String username, CondicionCrediticia cond) {
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);
        CreditConditionDto condDto = clientBalanceService.toCreditConditionDto(cond);
        String storeName = tiendaRepository.findById(cliente.getStoreId())
                .map(Tienda::getNombreComercial)
                .orElse("Tienda Credi");

        return new ClientDetailResponse(
                cliente.getIdCliente(),
                cliente.getCodigoCliente(),
                cliente.getTipoDocumento(),
                cliente.getNumeroDocumento(),
                cliente.getNombres(),
                cliente.getApellidos(),
                cliente.getNombreCompleto(),
                cliente.getTelefono(),
                cliente.getDireccion(),
                username,
                cliente.getEstado(),
                exposure.healthStatus(),
                cond.getMoneda(),
                cond.getLimiteCredito(),
                exposure.currentDebt(),
                exposure.availableCredit(),
                exposure.overdueDays(),
                cond.getDiaCorte(),
                cond.getDiaPago(),
                cond.getPlazoMaxMeses(),
                condDto.compAnnualEffectiveRateDecimal(),
                condDto.compMonthlyEffectiveRateDecimal(),
                cliente.getStoreId(),
                storeName,
                condDto);
    }

    private String resolveUsername(Cliente cliente) {
        if (cliente.getUserId() == null) {
            return "";
        }
        return usuarioRepository.findById(cliente.getUserId())
                .map(Usuario::getCorreo)
                .orElse("");
    }
}
