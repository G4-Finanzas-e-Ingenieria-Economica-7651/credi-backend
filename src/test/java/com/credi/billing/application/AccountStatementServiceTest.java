package com.credi.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

import com.credi.billing.application.dto.AccountStatementResponse;
import com.credi.billing.application.dto.ClientAccountViewResponse;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.iam.domain.model.Rol;
import com.credi.iam.domain.model.UserStatus;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.StoreStatus;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link AccountStatementService} covering merchant account statements
 * and authenticated customer self-service views.
 */
@ExtendWith(MockitoExtension.class)
class AccountStatementServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID CLIENT_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private ClientBalanceService clientBalanceService;

    private AccountStatementService service;
    private Cliente cliente;
    private CondicionCrediticia condition;
    private CreditConditionDto condDto;

    @BeforeEach
    void setUp() {
        service = new AccountStatementService(
                clienteRepository, usuarioRepository, tiendaRepository, clientBalanceService, FIXED_CLOCK);
        cliente = new Cliente(
                STORE_A, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                "Maria", "Mendoza", "987654321", "Av. Lima 452", ClientStatus.ACTIVO,
                LocalDateTime.of(2026, 9, 1, 9, 0));
        ReflectionTestUtils.setField(cliente, "idCliente", CLIENT_ID);
        condition = new CondicionCrediticia(
                cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                new BigDecimal("0.0350"), null, true, LocalDateTime.of(2026, 9, 1, 9, 0));
        condDto = new CreditConditionDto(
                UUID.randomUUID(), CurrencyCode.PEN, new BigDecimal("500.00"), 3, 25, LocalTime.of(23, 59), 5,
                RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null,
                new BigDecimal("0.0142457484"), new BigDecimal("0.1850"),
                RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null,
                new BigDecimal("0.0350"), true, LocalDateTime.of(2026, 9, 1, 9, 0));
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_A, null, "admin@donjose.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private ClientSummaryResponse summary(ClientHealthStatus healthStatus, int overdueDays) {
        return new ClientSummaryResponse(
                CLIENT_ID, "CLI-001", DocumentType.DNI, "72819043", "Maria", "Mendoza",
                "Maria Mendoza", "987654321", "Av. Lima 452", "maria.mendoza",
                ClientStatus.ACTIVO, healthStatus, CurrencyCode.PEN, new BigDecimal("500.00"),
                new BigDecimal("424.83"), new BigDecimal("75.17"), overdueDays, 25, 5, 3,
                new BigDecimal("0.1850"), new BigDecimal("0.0142457484"));
    }

    /**
     * Happy-path tests for merchant statements and self-service client account views.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies getMerchantAccountStatement returns overdue statement details and Art. 1257 breakdown.
         */
        @Test
        void getMerchantAccountStatementOverdueReturnsFullStatement() {
            // Arrange
            UUID cutoffId = UUID.randomUUID();
            Corte unpaidCutoff = new Corte(
                    CLIENT_ID, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(unpaidCutoff, "idCorte", cutoffId);
            ClientBalanceService.ClientExposureSnapshot exposure = new ClientBalanceService.ClientExposureSnapshot(
                    ClientHealthStatus.CON_ATRASO, 5, new BigDecimal("424.83"), new BigDecimal("75.17"),
                    new BigDecimal("0.07"), new BigDecimal("4.75"), new BigDecimal("138.03"),
                    new BigDecimal("142.78"), new BigDecimal("142.85"), unpaidCutoff, unpaidCutoff);
            Usuario portalUser = new Usuario(
                    new Rol("CLIENTE", "Cliente"), STORE_A, "maria.mendoza", "Maria Mendoza",
                    "hash", UserStatus.ACTIVO, LocalDateTime.of(2026, 9, 1, 9, 0));
            Tienda tienda = new Tienda(
                    "10459281731", "Bodega Don Jose EIRL", "Bodega Don Jose", "Bodega",
                    "Av. Fresnos", "987654100", StoreStatus.ACTIVA, LocalDateTime.of(2026, 8, 1, 8, 0));

            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.computeExposure(cliente, condition)).thenReturn(exposure);
            when(clientBalanceService.toCreditConditionDto(condition)).thenReturn(condDto);
            when(clientBalanceService.buildAccountPurchasesPage(cliente, condition, 0, 20))
                    .thenReturn(new ClientBalanceService.PagedAccountPurchases(List.of(), 0, 20, 0L, 0));
            when(clientBalanceService.buildClientPayments(cliente, condition)).thenReturn(List.of());
            when(usuarioRepository.findById(USER_ID)).thenReturn(Optional.of(portalUser));
            when(clientBalanceService.toClientSummary(cliente, condition, exposure, "maria.mendoza"))
                    .thenReturn(summary(ClientHealthStatus.CON_ATRASO, 5));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.of(tienda));

            // Act
            AccountStatementResponse response = service.getMerchantAccountStatement(CLIENT_ID);

            // Assert
            assertThat(response.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(response.queryDate()).isEqualTo(LocalDate.of(2026, 11, 10));
            assertThat(response.statusBadge()).isEqualTo("Con atraso · 5 días");
            assertThat(response.oldestUnpaidCutOffId()).isEqualTo(cutoffId);
            assertThat(response.imputationBreakdown().mora()).isEqualByComparingTo("0.07");
            assertThat(response.totalDueToday()).isEqualByComparingTo("142.85");
            assertThat(response.availableCredit()).isEqualByComparingTo("75.17");
        }

        /**
         * Verifies getClientAccountView returns self-service account summary for authenticated CLIENTE.
         */
        @Test
        void getClientAccountViewReturnsAuthenticatedClientOverview() {
            // Arrange
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(USER_ID, "CLIENTE", STORE_A, CLIENT_ID, "maria.mendoza"));
            Corte latestPaid = new Corte(
                    CLIENT_ID, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("250.00"), new BigDecimal("1.66"), new BigDecimal("251.66"),
                    CutoffStatus.PAGADO);
            ClientBalanceService.ClientExposureSnapshot exposure = new ClientBalanceService.ClientExposureSnapshot(
                    ClientHealthStatus.AL_DIA, 0, new BigDecimal("281.98"), new BigDecimal("218.02"),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, null, latestPaid);
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.computeExposure(cliente, condition)).thenReturn(exposure);
            when(clientBalanceService.toCreditConditionDto(condition)).thenReturn(condDto);
            when(clientBalanceService.buildAccountPurchasesPage(cliente, condition, 0, 20))
                    .thenReturn(new ClientBalanceService.PagedAccountPurchases(List.of(), 0, 20, 0L, 0));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());

            // Act
            ClientAccountViewResponse view = service.getClientAccountView();

            // Assert
            assertThat(view.storeName()).isEqualTo("Tienda Credi");
            assertThat(view.clientCode()).isEqualTo("CLI-001");
            assertThat(view.dueDate()).isEqualTo(LocalDate.of(2026, 11, 5));
            assertThat(view.availableCredit()).isEqualByComparingTo("218.02");
        }

        /**
         * Verifies header uses latestClosedCutoff when no overdue cut-off exists and exposes upcoming totals.
         */
        @Test
        void getMerchantAccountStatementUsesLatestClosedCutoffAndExposesUpcomingTotals() {
            // Arrange
            Corte octPaid = new Corte(
                    CLIENT_ID, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("100.00"), new BigDecimal("1.00"), new BigDecimal("101.00"),
                    CutoffStatus.PAGADO);
            Corte futureGenerated = new Corte(
                    CLIENT_ID, LocalDateTime.of(2026, 11, 25, 23, 59), LocalDate.of(2026, 12, 5),
                    new BigDecimal("80.00"), new BigDecimal("1.20"), new BigDecimal("81.20"),
                    CutoffStatus.GENERADO);
            ClientBalanceService.ClientExposureSnapshot exposure = new ClientBalanceService.ClientExposureSnapshot(
                    ClientHealthStatus.AL_DIA, 0, new BigDecimal("81.20"), new BigDecimal("418.80"),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, null, futureGenerated, new BigDecimal("81.20"),
                    LocalDate.of(2026, 12, 5), octPaid);
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.computeExposure(cliente, condition)).thenReturn(exposure);
            when(clientBalanceService.toCreditConditionDto(condition)).thenReturn(condDto);
            when(clientBalanceService.buildAccountPurchasesPage(cliente, condition, 1, 10))
                    .thenReturn(new ClientBalanceService.PagedAccountPurchases(List.of(), 1, 10, 12L, 2));
            when(clientBalanceService.buildClientPayments(cliente, condition)).thenReturn(List.of());
            when(usuarioRepository.findById(USER_ID)).thenReturn(Optional.empty());
            when(clientBalanceService.toClientSummary(cliente, condition, exposure, ""))
                    .thenReturn(summary(ClientHealthStatus.AL_DIA, 0));
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());

            // Act
            AccountStatementResponse response = service.getMerchantAccountStatement(CLIENT_ID, 1, 10);

            // Assert
            assertThat(response.cutOffDateTime()).isEqualTo(LocalDateTime.of(2026, 10, 25, 23, 59));
            assertThat(response.paymentDueDate()).isEqualTo(LocalDate.of(2026, 11, 5));
            assertThat(response.totalDueToday()).isEqualByComparingTo("0.00");
            assertThat(response.upcomingCutoffsTotal()).isEqualByComparingTo("81.20");
            assertThat(response.nextUpcomingDueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(response.purchasesPage()).isEqualTo(1);
            assertThat(response.purchasesSize()).isEqualTo(10);
            assertThat(response.purchasesTotalElements()).isEqualTo(12L);
            assertThat(response.purchasesTotalPages()).isEqualTo(2);
        }
    }

    /**
     * Error-path tests for missing clients and cross-tenant statement requests.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies missing client and cross-tenant merchant access throw appropriate exceptions.
         */
        @Test
        void getMerchantAccountStatementRejectsMissingAndCrossTenantClients() {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            UUID storeBClientId = UUID.randomUUID();
            Cliente storeBClient = new Cliente(
                    STORE_B, USER_ID, "CLI-001", DocumentType.DNI, "99887766",
                    "Other", "Store", "999", null, ClientStatus.ACTIVO, LocalDateTime.of(2026, 9, 1, 9, 0));
            when(clienteRepository.findById(unknownId)).thenReturn(Optional.empty());
            when(clienteRepository.findById(storeBClientId)).thenReturn(Optional.of(storeBClient));

            // Act
            Throwable notFoundThrown = catchThrowable(() -> service.getMerchantAccountStatement(unknownId));
            Throwable crossTenantThrown = catchThrowable(() -> service.getMerchantAccountStatement(storeBClientId));

            // Assert
            assertThat(notFoundThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }

        /**
         * Verifies getClientAccountView throws ResourceNotFoundException when client profile is absent.
         */
        @Test
        void getClientAccountViewThrowsWhenClientMissing() {
            // Arrange
            TenantContext.setCurrentPrincipal(
                    new AuthenticatedPrincipal(USER_ID, "CLIENTE", STORE_A, CLIENT_ID, "maria.mendoza"));
            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.getClientAccountView());

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Neutral and boundary tests for BLOQUEADO and AL_DIA badges without any cut-offs.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies status badges and null cut-off timestamps when no cut-off statements exist.
         */
        @Test
        void getMerchantAccountStatementHandlesBlockedAndNoCutoffNeutralStates() {
            // Arrange
            Cliente noUserClient = new Cliente(
                    STORE_A, null, "CLI-003", DocumentType.DNI, "10928374",
                    "Jorge", "Benitez", "987654323", null, ClientStatus.BLOQUEADO,
                    LocalDateTime.of(2026, 8, 1, 9, 0));
            ReflectionTestUtils.setField(noUserClient, "idCliente", CLIENT_ID);
            ClientBalanceService.ClientExposureSnapshot blockedExposure =
                    new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.BLOQUEADO, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null);
            ClientBalanceService.ClientExposureSnapshot currentExposure =
                    new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            BigDecimal.ZERO, null, null);

            when(clienteRepository.findById(CLIENT_ID)).thenReturn(Optional.of(noUserClient));
            when(clientBalanceService.requireActiveCondition(CLIENT_ID)).thenReturn(condition);
            when(clientBalanceService.toCreditConditionDto(condition)).thenReturn(condDto);
            when(clientBalanceService.buildAccountPurchasesPage(noUserClient, condition, 0, 20))
                    .thenReturn(new ClientBalanceService.PagedAccountPurchases(List.of(), 0, 20, 0L, 0));
            when(clientBalanceService.buildClientPayments(noUserClient, condition)).thenReturn(List.of());
            when(tiendaRepository.findById(STORE_A)).thenReturn(Optional.empty());
            when(clientBalanceService.computeExposure(noUserClient, condition))
                    .thenReturn(blockedExposure)
                    .thenReturn(currentExposure);
            when(clientBalanceService.toClientSummary(noUserClient, condition, blockedExposure, ""))
                    .thenReturn(summary(ClientHealthStatus.BLOQUEADO, 0));
            when(clientBalanceService.toClientSummary(noUserClient, condition, currentExposure, ""))
                    .thenReturn(summary(ClientHealthStatus.AL_DIA, 0));

            // Act
            AccountStatementResponse blockedRes = service.getMerchantAccountStatement(CLIENT_ID);
            AccountStatementResponse currentRes = service.getMerchantAccountStatement(CLIENT_ID);

            // Assert
            assertThat(blockedRes.statusBadge()).isEqualTo("Bloqueado");
            assertThat(blockedRes.cutOffDateTime()).isNull();
            assertThat(blockedRes.paymentDueDate()).isNull();
            assertThat(currentRes.statusBadge()).isEqualTo("Al día");
        }
    }
}
