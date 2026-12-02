package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.credit.application.dto.ClientDetailResponse;
import com.credi.credit.application.dto.ClientHealthStatus;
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
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.application.RateCapService;
import com.credi.store.domain.model.RateKind;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link ClientCreditService} covering store-scoped customer onboarding,
 * BCRP rate cap enforcement, cross-store DNI independence, condition versioning, and exposure summaries.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ClientCreditServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-20T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CondicionCrediticiaRepository condicionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private RolRepository rolRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private RateCapService rateCapService;
    @Mock
    private ClientBalanceService clientBalanceService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private PasswordGenerator passwordGenerator;
    @Mock
    private AuditLogService auditLogService;

    private FinancialEngine financialEngine;
    private ClientCreditService service;

    @BeforeEach
    void setUp() {
        financialEngine = new FinancialEngine();
        service = new ClientCreditService(
                clienteRepository,
                condicionRepository,
                usuarioRepository,
                rolRepository,
                tiendaRepository,
                rateCapService,
                financialEngine,
                clientBalanceService,
                passwordEncoder,
                passwordGenerator,
                auditLogService,
                FIXED_CLOCK);
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_A, null, "admin@store.pe"));
        Mockito.lenient().when(clientBalanceService.toCreditConditionDto(any()))
                .thenReturn(new CreditConditionDto(
                        UUID.randomUUID(), CurrencyCode.PEN, new BigDecimal("1000.00"),
                        12, 20, LocalTime.of(20, 0), 26,
                        RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                        new BigDecimal("0.0142457484"), new BigDecimal("0.1850"),
                        RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0800"), null,
                        new BigDecimal("0.0800"), true, LocalDateTime.now(FIXED_CLOCK)));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private CreditConditionInputDto validConditionInput(BigDecimal compRate, BigDecimal moraRate) {
        return new CreditConditionInputDto(
                CurrencyCode.PEN,
                new BigDecimal("1000.00"),
                12,
                20,
                LocalTime.of(20, 0),
                26,
                RateType.EFECTIVA,
                RatePeriod.ANUAL,
                compRate,
                null,
                RateType.EFECTIVA,
                RatePeriod.ANUAL,
                moraRate,
                null,
                true);
    }

    private ClientBalanceService.ClientExposureSnapshot emptyExposure(BigDecimal limit) {
        return new ClientBalanceService.ClientExposureSnapshot(
                ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, limit,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, null, null);
    }

    /**
     * Happy-path tests for customer onboarding, versioning, status updates, and cross-store DNI.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that creating a valid client persists user, client, and initial credit condition.
         */
        @Test
        void createClientValidRequestPersistsClientAndReturnsTemporaryPassword() {
            // Arrange
            CreateClientRequest request = new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321",
                    "Av. Lima 123", "ana.torres@credi.pe",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));
            Rol clientRole = new Rol("CLIENTE", "Cliente");
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1000"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1500"));
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_A, DocumentType.DNI, "44556677")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("ana.torres@credi.pe")).thenReturn(false);
            when(rolRepository.findByNombre("CLIENTE")).thenReturn(Optional.of(clientRole));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("Temp#1234");
            when(passwordEncoder.encode("Temp#1234")).thenReturn("hashed");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clienteRepository.countByStoreId(STORE_A)).thenReturn(0L);
            when(clienteRepository.existsByStoreIdAndCodigoCliente(STORE_A, "CLI-001")).thenReturn(true);
            when(clienteRepository.existsByStoreIdAndCodigoCliente(STORE_A, "CLI-002")).thenReturn(false);
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(condicionRepository.save(any(CondicionCrediticia.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("1000.00")));

            // Act
            CreateClientResponse response = service.createClient(request);

            // Assert
            assertThat(response.temporaryPassword()).isEqualTo("Temp#1234");
            assertThat(response.client().documentNumber()).isEqualTo("44556677");
            assertThat(response.client().clientCode()).isEqualTo("CLI-002");
            org.mockito.ArgumentCaptor<Usuario> userCaptor = org.mockito.ArgumentCaptor.forClass(Usuario.class);
            verify(usuarioRepository).save(userCaptor.capture());
            assertThat(userCaptor.getValue().isMustChangePassword()).isTrue();
            verify(condicionRepository).save(any(CondicionCrediticia.class));
            verify(auditLogService).logCurrent(eq("ACTIVAR_CREDITO"), eq("CLIENTE"), any(), any());
        }

        /**
         * Verifies that the same DNI can be registered independently in two different stores.
         */
        @Test
        void createClientSameDniAllowedInTwoDifferentStores() {
            // Arrange
            String sharedDni = "72819043";
            Rol clientRole = new Rol("CLIENTE", "Cliente");
            CreateClientRequest storeAReq = new CreateClientRequest(
                    DocumentType.DNI, sharedDni, "Ana", "Torres", "987654321",
                    null, "ana.storea@credi.pe",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));
            CreateClientRequest storeBReq = new CreateClientRequest(
                    DocumentType.DNI, sharedDni, "Ana", "Torres", "987654322",
                    null, "ana.storeb@credi.pe",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));

            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1000"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1500"));
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_A, DocumentType.DNI, sharedDni)).thenReturn(false);
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_B, DocumentType.DNI, sharedDni)).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase(any())).thenReturn(false);
            when(rolRepository.findByNombre("CLIENTE")).thenReturn(Optional.of(clientRole));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("Temp#1234");
            when(passwordEncoder.encode("Temp#1234")).thenReturn("hashed");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(condicionRepository.save(any(CondicionCrediticia.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findById(any())).thenReturn(Optional.empty());
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("1000.00")));

            // Act
            CreateClientResponse responseA = service.createClient(storeAReq);
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_B, null, "admin@storeb.pe"));
            CreateClientResponse responseB = service.createClient(storeBReq);

            // Assert
            assertThat(responseA.client().storeId()).isEqualTo(STORE_A);
            assertThat(responseB.client().storeId()).isEqualTo(STORE_B);
            assertThat(responseA.client().documentNumber()).isEqualTo(sharedDni);
            assertThat(responseB.client().documentNumber()).isEqualTo(sharedDni);
        }

        /**
         * Verifies that {@link ClientCreditService#getClient(UUID)} returns the owned customer detail.
         */
        @Test
        void getClientOwnedClientReturnsClientDetail() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = new Cliente(
                    STORE_A, USER_ID, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            CondicionCrediticia cond = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 6, (short) 20,
                    LocalTime.of(20, 0), (short) 26, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0800"), null, true, LocalDateTime.now(FIXED_CLOCK));
            Tienda tienda = new Tienda(
                    "20512345678", "Bodega SAC", "Bodega Don Jose", "Bodega",
                    "Av. Lima", "999", StoreStatus.ACTIVA, LocalDateTime.now(FIXED_CLOCK));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(any())).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond)).thenReturn(
                    emptyExposure(new BigDecimal("500.00")));
            when(usuarioRepository.findById(USER_ID)).thenReturn(Optional.empty());
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.of(tienda));

            // Act
            ClientDetailResponse detail = service.getClient(clientId);

            // Assert
            assertThat(detail.clientCode()).isEqualTo("CLI-001");
            assertThat(detail.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(detail.availableCredit()).isEqualByComparingTo("500.00");
        }

        /**
         * Verifies that updating credit conditions closes the previous version and creates a new one.
         */
        @Test
        void updateClientWithChangedTermsVersionsCreditConditionAndUpdatesUser() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            UUID portalUserId = UUID.randomUUID();
            Cliente cliente = new Cliente(
                    STORE_A, portalUserId, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia current = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 6, (short) 20,
                    LocalTime.of(20, 0), (short) 26, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350000000"), null, true, LocalDateTime.now(FIXED_CLOCK));
            Usuario portalUser = new Usuario(
                    new Rol("CLIENTE", "Cliente"), STORE_A, "luis.perez", "Luis Perez",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            CreditConditionInputDto updatedTerms = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("900.00"), 12, 20, LocalTime.of(20, 0), 26,
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.1800000000"), 30,
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.0300000000"), 30, true);
            UpdateClientRequest request = new UpdateClientRequest(
                    "Luis Alberto", "Perez Diaz", "999777666", "  ", updatedTerms);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1000"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1500"));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(usuarioRepository.findById(portalUserId)).thenReturn(Optional.of(portalUser));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(current);
            when(condicionRepository.save(any(CondicionCrediticia.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("900.00")));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());

            // Act
            ClientDetailResponse detail = service.updateClient(clientId, request);

            // Assert
            assertThat(current.getVigenteHasta()).isNotNull();
            assertThat(portalUser.getNombreCompleto()).isEqualTo("Luis Alberto Perez Diaz");
            assertThat(detail.username()).isEqualTo("luis.perez");
            verify(condicionRepository).saveAndFlush(current);
            verify(condicionRepository).save(any(CondicionCrediticia.class));
        }

        /**
         * Verifies that updating client status persists the new standing and audits the transition.
         */
        @Test
        void updateClientStatusPersistsStatusAndAuditsChange() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = new Cliente(
                    STORE_A, null, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia cond = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 6, (short) 20,
                    LocalTime.of(20, 0), (short) 26, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0800"), null, true, LocalDateTime.now(FIXED_CLOCK));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("500.00")));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());

            // Act
            ClientDetailResponse detail = service.updateClientStatus(clientId, ClientStatus.BLOQUEADO);

            // Assert
            assertThat(detail.status()).isEqualTo(ClientStatus.BLOQUEADO);
            verify(auditLogService).logCurrent(eq("CAMBIAR_ESTADO_CLIENTE"), eq("CLIENTE"), any(), any());
        }
    }

    /**
     * Error and business-rule violation tests for duplicate documents, BCRP caps, and cross-tenant guards.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that registering a duplicate DNI within the same store throws BusinessRuleViolationException.
         */
        @Test
        void createClientDuplicateDocumentInSameStoreThrowsBusinessRuleViolation() {
            // Arrange
            CreateClientRequest request = new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321",
                    null, "ana@credi.pe",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1000"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1500"));
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_A, DocumentType.DNI, "44556677")).thenReturn(true);

            // Act
            Throwable thrown = catchThrowable(() -> service.createClient(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("44556677");
        }

        /**
         * Verifies that a rate exceeding the BCRP cap throws BusinessRuleViolationException.
         */
        @Test
        void createClientRateAboveBcrpCapThrowsBusinessRuleViolation() {
            // Arrange
            CreateClientRequest request = new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321",
                    null, "ana@credi.pe",
                    validConditionInput(new BigDecimal("1.2500"), new BigDecimal("0.0800")));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1413"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1712"));

            // Act
            Throwable thrown = catchThrowable(() -> service.createClient(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("Compensatory TEA");
        }

        /**
         * Verifies that missing Law 27291 consent, missing mora rate, or duplicate username is rejected.
         */
        @Test
        void createClientMissingConsentMissingMoraOrDuplicateUsernameThrows() {
            // Arrange
            CreditConditionInputDto noLawConsent = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 20, LocalTime.of(20, 0), 26,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0800"), null, false);
            CreditConditionInputDto noMora = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 20, LocalTime.of(20, 0), 26,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    null, null, null, null, true);
            CreateClientRequest dupUserReq = new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321",
                    null, "used@credi.pe",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));
            when(rateCapService.getActiveMaxTea(any(), any())).thenReturn(new BigDecimal("1.5000"));
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_A, DocumentType.DNI, "44556677")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("used@credi.pe")).thenReturn(true);

            // Act
            Throwable consentThrown = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321", null, "a@pe", noLawConsent)));
            Throwable moraThrown = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "44556677", "Ana", "Torres", "987654321", null, "b@pe", noMora)));
            Throwable dupUserThrown = catchThrowable(() -> service.createClient(dupUserReq));

            // Assert
            assertThat(consentThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(moraThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(dupUserThrown).isInstanceOf(BusinessRuleViolationException.class);
        }

        /**
         * Verifies that requesting a non-existent client or cross-tenant client throws appropriately.
         */
        @Test
        void getClientNotFoundOrCrossTenantThrowsException() {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            UUID storeBClientId = UUID.randomUUID();
            Cliente storeBClient = new Cliente(
                    STORE_B, USER_ID, "CLI-001", DocumentType.DNI, "99887766",
                    "Other", "Store", "999", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            when(clienteRepository.findById(unknownId)).thenReturn(Optional.empty());
            when(clienteRepository.findById(storeBClientId)).thenReturn(Optional.of(storeBClient));

            // Act
            Throwable notFoundThrown = catchThrowable(() -> service.getClient(unknownId));
            Throwable crossTenantThrown = catchThrowable(() -> service.getClient(storeBClientId));

            // Assert
            assertThat(notFoundThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies invalid document numbers by type, installments over 12, and missing nominal capDays fail.
         */
        @Test
        void createClientRejectsInvalidDocumentMaxInstallmentsAndMissingNominalCapDays() {
            // Arrange
            CreditConditionInputDto overMaxInstallments = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 13, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreditConditionInputDto missingCompCap = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.1800"), 0,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreditConditionInputDto missingMoraCap = new CreditConditionInputDto(
                    CurrencyCode.PEN, new BigDecimal("500.00"), 6, 25, LocalTime.of(23, 59), 5,
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.0350"), null, true);
            CreditConditionInputDto validCond = validConditionInput(
                    new BigDecimal("0.1850"), new BigDecimal("0.0350"));

            // Act
            Throwable badDni = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "123", "Ana", "Torres", "987654321", null, "a@pe", validCond)));
            Throwable badCe = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.CE, "12345", "Ana", "Torres", "987654321", null, "b@pe", validCond)));
            Throwable badHorizon = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Ana", "Torres", "987654321", null, "c@pe", overMaxInstallments)));
            Throwable badCompCap = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Ana", "Torres", "987654321", null, "d@pe", missingCompCap)));
            Throwable badMoraCap = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Ana", "Torres", "987654321", null, "e@pe", missingMoraCap)));

            // Assert
            assertThat(badDni)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_DOCUMENT_NUMBER");
            assertThat(badCe)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_DOCUMENT_NUMBER");
            assertThat(badHorizon)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_MAX_INSTALLMENTS");
            assertThat(badCompCap)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "COMP_CAP_DAYS_REQUIRED");
            assertThat(badMoraCap)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "MORA_CAP_DAYS_REQUIRED");
        }

        /**
         * Verifies invalid phone numbers, names with digits, and invalid usernames fail service validation.
         */
        @Test
        void createAndUpdateClientRejectInvalidPhoneNameAndUsername() {
            // Arrange
            CreditConditionInputDto validCond = validConditionInput(
                    new BigDecimal("0.1850"), new BigDecimal("0.0350"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA))
                    .thenReturn(new BigDecimal("1.1000"));
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA))
                    .thenReturn(new BigDecimal("0.1500"));

            UUID clientId = UUID.randomUUID();
            Cliente existing = new Cliente(
                    STORE_A, null, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(existing));

            // Act
            Throwable badPhone = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Maria", "Mendoza", "+51 987 654 321sasd",
                    null, "maria.mendoza", validCond)));
            Throwable badName = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Maria123", "Mendoza", "+51 987 654 321",
                    null, "maria.mendoza", validCond)));
            Throwable badUser = catchThrowable(() -> service.createClient(new CreateClientRequest(
                    DocumentType.DNI, "12345678", "Maria", "Mendoza", "987654321",
                    null, "maria mendoza!", validCond)));
            Throwable badUpdateName = catchThrowable(() -> service.updateClient(clientId, new UpdateClientRequest(
                    "Maria123", "Mendoza", "987654321", null, validCond)));

            // Assert
            assertThat(badPhone)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PHONE");
            assertThat(badName)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PERSON_NAME");
            assertThat(badUser)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_USERNAME");
            assertThat(badUpdateName)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "INVALID_PERSON_NAME");
        }
    }

    /**
     * Neutral and boundary tests for exact BCRP cap equality, unchanged updates, and search filtering.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies that rates exactly equal to the BCRP cap succeed without violation.
         */
        @Test
        void createClientRateEqualToExactBcrpCapSucceeds() {
            // Arrange
            BigDecimal exactCompCap = new BigDecimal("1.1413000000");
            BigDecimal exactMoraCap = new BigDecimal("0.1712000000");
            CreateClientRequest request = new CreateClientRequest(
                    DocumentType.DNI, "55667788", "Luis", "Vega", "987654321",
                    null, "luis.vega@credi.pe", validConditionInput(exactCompCap, exactMoraCap));
            Rol clientRole = new Rol("CLIENTE", "Cliente");
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA)).thenReturn(exactCompCap);
            when(rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.MORATORIA)).thenReturn(exactMoraCap);
            when(clienteRepository.existsByStoreIdAndTipoDocumentoAndNumeroDocumento(
                    STORE_A, DocumentType.DNI, "55667788")).thenReturn(false);
            when(usuarioRepository.existsByCorreoIgnoreCase("luis.vega@credi.pe")).thenReturn(false);
            when(rolRepository.findByNombre("CLIENTE")).thenReturn(Optional.of(clientRole));
            when(passwordGenerator.generateTemporaryPassword()).thenReturn("Temp#1234");
            when(passwordEncoder.encode("Temp#1234")).thenReturn("hashed");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(condicionRepository.save(any(CondicionCrediticia.class))).thenAnswer(inv -> inv.getArgument(0));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("1000.00")));

            // Act
            CreateClientResponse response = service.createClient(request);

            // Assert
            assertThat(response.client().documentNumber()).isEqualTo("55667788");
        }

        /**
         * Verifies that updating profile fields without changing terms keeps the existing condition open.
         */
        @Test
        void updateClientUnchangedTermsDoesNotCloseCondition() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = new Cliente(
                    STORE_A, null, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", "Av. 1", ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia current = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("1000.00"), (short) 12, (short) 20,
                    LocalTime.of(20, 0), (short) 26, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0800000000"), null, true, LocalDateTime.now(FIXED_CLOCK));
            UpdateClientRequest request = new UpdateClientRequest(
                    "Luis", "Perez", "999000111", "Av. 2",
                    validConditionInput(new BigDecimal("0.1850"), new BigDecimal("0.0800")));

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(rateCapService.getActiveMaxTea(any(), any())).thenReturn(new BigDecimal("1.5000"));
            when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(current);
            when(clientBalanceService.computeExposure(any(), any())).thenReturn(
                    emptyExposure(new BigDecimal("1000.00")));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());

            // Act
            ClientDetailResponse detail = service.updateClient(clientId, request);

            // Assert
            assertThat(detail.phone()).isEqualTo("999000111");
            assertThat(current.getVigenteHasta()).isNull();
            verify(condicionRepository, never()).save(any());
        }

        /**
         * Verifies that {@link ClientCreditService#listClients(String, ClientStatus)} filters by search and status.
         */
        @Test
        void listClientsFiltersBySearchAndStatus() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente activeClient = new Cliente(
                    STORE_A, USER_ID, "CLI-001", DocumentType.DNI, "12345678",
                    "Luis", "Perez", "999888777", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(activeClient, "idCliente", clientId);
            CondicionCrediticia cond = new CondicionCrediticia(
                    activeClient, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 6, (short) 20,
                    LocalTime.of(20, 0), (short) 26, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0800"), null, true, LocalDateTime.now(FIXED_CLOCK));
            Usuario portalUser = new Usuario(
                    new Rol("CLIENTE", "Cliente"), STORE_A, "luis.perez", "Luis Perez",
                    "hash", UserStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(portalUser, "idUsuario", USER_ID);
            when(clienteRepository.findByStoreIdOrderByCodigoClienteAsc(STORE_A)).thenReturn(List.of(activeClient));
            when(usuarioRepository.findAllById(any())).thenReturn(List.of(portalUser));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(activeClient, cond)).thenReturn(
                    emptyExposure(new BigDecimal("500.00")));
            when(clientBalanceService.toClientSummary(eq(activeClient), eq(cond), any(), eq("luis.perez")))
                    .thenReturn(new ClientSummaryResponse(
                            clientId, "CLI-001", DocumentType.DNI, "12345678", "Luis", "Perez",
                            "Luis Perez", "999888777", null, "luis.perez", ClientStatus.ACTIVO,
                            ClientHealthStatus.AL_DIA, CurrencyCode.PEN, new BigDecimal("500.00"),
                            BigDecimal.ZERO, new BigDecimal("500.00"), 0, 20, 26, 6,
                            new BigDecimal("0.1850"), new BigDecimal("0.0142457484")));

            // Act
            List<ClientSummaryResponse> noMatches = service.listClients(null, ClientStatus.BLOQUEADO);
            List<ClientSummaryResponse> matched = service.listClients("perez", ClientStatus.ACTIVO);

            // Assert
            assertThat(noMatches).isEmpty();
            assertThat(matched).hasSize(1);
            assertThat(matched.get(0).clientCode()).isEqualTo("CLI-001");
        }
    }
}
