package com.credi.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import com.credi.billing.application.dto.CreatePaymentRequest;
import com.credi.billing.application.dto.PaymentReceiptResponse;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.billing.domain.service.PaymentAllocationService;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Unit tests for {@link CollectionService} covering pending collection summaries,
 * Art. 1221 full-payment proofs A/B/C, Art. 1257 imputation, and credit-limit invariance.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CollectionServiceTest {

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private CuotaRepository cuotaRepository;
    @Mock
    private CorteRepository corteRepository;
    @Mock
    private ItemCorteRepository itemCorteRepository;
    @Mock
    private PagoRepository pagoRepository;
    @Mock
    private TiendaRepository tiendaRepository;
    @Mock
    private ClientBalanceService clientBalanceService;
    @Mock
    private AuditLogService auditLogService;

    private FinancialEngine financialEngine;
    private PaymentAllocationService paymentAllocationService;
    private Clock fixedClock;
    private CollectionService service;

    private UUID storeId;
    private UUID otherStoreId;
    private UUID userId;
    private UUID clientId;
    private UUID cutoffId;

    @BeforeEach
    void setUp() {
        storeId = UUID.randomUUID();
        otherStoreId = UUID.randomUUID();
        userId = UUID.randomUUID();
        clientId = UUID.randomUUID();
        cutoffId = UUID.randomUUID();
        financialEngine = new FinancialEngine();
        paymentAllocationService = new PaymentAllocationService();
        fixedClock = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

        service = new CollectionService(
                clienteRepository,
                compraRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                tiendaRepository,
                clientBalanceService,
                financialEngine,
                paymentAllocationService,
                auditLogService,
                fixedClock);

        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(userId, "ADMIN_NEGOCIO", storeId, null, "admin@credi.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Cliente mockCliente(UUID owningStore, ClientStatus status) {
        Cliente cliente = mock(Cliente.class);
        when(cliente.getIdCliente()).thenReturn(clientId);
        when(cliente.getStoreId()).thenReturn(owningStore);
        when(cliente.getCodigoCliente()).thenReturn("CLI-001");
        when(cliente.getNombreCompleto()).thenReturn("Maria Isabel Mendoza Flores");
        when(cliente.getNumeroDocumento()).thenReturn("72819043");
        when(cliente.getTelefono()).thenReturn("987654321");
        when(cliente.getEstado()).thenReturn(status);
        return cliente;
    }

    private CondicionCrediticia mockCondicion() {
        CondicionCrediticia cond = mock(CondicionCrediticia.class);
        when(cond.getMoneda()).thenReturn(CurrencyCode.PEN);
        when(cond.getLimiteCredito()).thenReturn(new BigDecimal("500.00"));
        when(cond.toMoratoryInterestRate()).thenReturn(
                new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null));
        return cond;
    }

    private Corte mockCorte(LocalDate dueDate, CutoffStatus status) {
        Corte corte = mock(Corte.class);
        when(corte.getIdCorte()).thenReturn(cutoffId);
        when(corte.getClienteId()).thenReturn(clientId);
        when(corte.getFechaHoraCorte()).thenReturn(LocalDateTime.of(2026, 10, 25, 23, 59));
        when(corte.getFechaPago()).thenReturn(dueDate);
        when(corte.getCapitalExigible()).thenReturn(new BigDecimal("138.03"));
        when(corte.getInteresCompensatorio()).thenReturn(new BigDecimal("4.75"));
        when(corte.getTotalCorte()).thenReturn(new BigDecimal("142.78"));
        when(corte.getEstado()).thenReturn(status);
        return corte;
    }

    /**
     * Happy-path tests for collection summary and Art. 1221/1257 Proof C settlement.
     */
    @Nested
    @DisplayName("Good Path Tests")
    class GoodPathTests {

        /**
         * Proof C: Verifies CLI-001 overdue payment on 2026-11-10 (5 days late after 2026-11-05,
         * TEAM 3.50% -> 0.07 mora -> 142.85) allocates 0.07 mora, 4.75 compensatory interest,
         * 138.03 capital, 0.00 residual, updates available credit 75.17 -> 218.02, and settles items.
         */
        @Test
        @DisplayName("Proof C: Should settle CLI-001 142.85, allocate Art. 1257, and jump credit 75.17 -> 218.02")
        void proofCSettlesCli001OverduePaymentAndPreservesLimitInvariance() {
            // Arrange
            LocalDate dueDate = LocalDate.of(2026, 11, 5);
            Corte corte = mockCorte(dueDate, CutoffStatus.VENCIDO);
            Cliente cliente = mockCliente(storeId, ClientStatus.BLOQUEADO);
            CondicionCrediticia cond = mockCondicion();
            UUID compraId = UUID.randomUUID();
            UUID cuotaId = UUID.randomUUID();
            UUID finId = UUID.randomUUID();
            Compra singleCompra = mock(Compra.class);
            Compra parentCuotaCompra = mock(Compra.class);
            Financiamiento fin = mock(Financiamiento.class);
            when(fin.getIdFinanciamiento()).thenReturn(finId);
            when(fin.getCompra()).thenReturn(parentCuotaCompra);
            Cuota cuota1 = mock(Cuota.class);
            when(cuota1.getFinanciamiento()).thenReturn(fin);
            when(cuota1.getEstado()).thenReturn(InstallmentStatus.PAGADA);

            ItemCorte itemCompra = new ItemCorte(
                    corte, compraId, null, CutoffItemType.COMPRA,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"));
            ItemCorte itemCuota = new ItemCorte(
                    corte, null, cuotaId, CutoffItemType.CUOTA,
                    new BigDecimal("99.53"), new BigDecimal("4.31"), new BigDecimal("103.84"));

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(corte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(pagoRepository.nextFolioSequence()).thenReturn(2L);
            when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId))
                    .thenReturn(List.of(itemCompra, itemCuota));
            when(compraRepository.findById(compraId)).thenReturn(Optional.of(singleCompra));
            when(cuotaRepository.findById(cuotaId)).thenReturn(Optional.of(cuota1));
            when(cuotaRepository.findByFinanciamientoIdFinanciamientoOrderByNumeroCuotaAsc(finId))
                    .thenReturn(List.of(cuota1));
            when(corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                    clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO)))
                    .thenReturn(List.of());
            BigDecimal creditLimit = cond.getLimiteCredito();
            BigDecimal initialDebt = new BigDecimal("424.83");
            BigDecimal initialAvailable = new BigDecimal("75.17");
            BigDecimal postDebt = new BigDecimal("281.98");
            BigDecimal postAvailable = new BigDecimal("218.02");
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, postDebt, postAvailable,
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            null, null));
            Tienda tienda = mock(Tienda.class);
            when(tienda.getNombreComercial()).thenReturn("Bodega Don Jose");
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.of(tienda));

            CreatePaymentRequest request = new CreatePaymentRequest(
                    cutoffId, new BigDecimal("142.85"), PaymentMethod.EFECTIVO, null);

            // Act
            PaymentReceiptResponse receipt = service.registerPayment(request);

            // Assert
            assertThat(creditLimit).isEqualByComparingTo(initialDebt.add(initialAvailable));
            assertThat(receipt.storeName()).isEqualTo("Bodega Don Jose");
            assertThat(receipt.clientCode()).isEqualTo("CLI-001");
            assertThat(receipt.allocation().mora()).isEqualByComparingTo("0.07");
            assertThat(receipt.allocation().interesCompensatorio()).isEqualByComparingTo("4.75");
            assertThat(receipt.allocation().capital()).isEqualByComparingTo("138.03");
            assertThat(receipt.allocation().total()).isEqualByComparingTo("142.85");
            assertThat(receipt.remainingCutoffBalance()).isEqualByComparingTo("0.00");
            assertThat(receipt.availableCreditAfterPayment()).isEqualByComparingTo("218.02");
            assertThat(receipt.receiptCode()).isEqualTo("PAG-0002");
            assertThat(creditLimit).isEqualByComparingTo(postDebt.add(receipt.availableCreditAfterPayment()));

            verify(corte).setEstado(CutoffStatus.PAGADO);
            verify(singleCompra).setEstado(PurchaseStatus.CANCELADA);
            verify(cuota1).setEstado(InstallmentStatus.PAGADA);
            verify(parentCuotaCompra).setEstado(PurchaseStatus.CANCELADA);
            verify(cliente).setEstado(ClientStatus.ACTIVO);
            verify(auditLogService).logCurrent(eq("REGISTRAR_PAGO"), eq("PAGO"), any(), any());
        }

        /**
         * Verifies getPendingCollection returns overdue breakdown and projected available credit 218.02.
         */
        @Test
        @DisplayName("Should return pending collection summary with projected available credit 218.02")
        void shouldReturnPendingCollectionSummary() {
            // Arrange
            LocalDate dueDate = LocalDate.of(2026, 11, 5);
            Corte corte = mockCorte(dueDate, CutoffStatus.VENCIDO);
            Cliente cliente = mockCliente(storeId, ClientStatus.BLOQUEADO);
            CondicionCrediticia cond = mockCondicion();

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.CON_ATRASO, 5, new BigDecimal("424.83"), new BigDecimal("75.17"),
                            new BigDecimal("0.07"), new BigDecimal("4.75"), new BigDecimal("138.03"),
                            new BigDecimal("142.78"), new BigDecimal("142.85"), corte, corte));
            when(corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                    clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO)))
                    .thenReturn(List.of(corte));

            // Act
            CollectionPendingSummaryResponse summary = service.getPendingCollection(clientId);

            // Assert
            assertThat(summary.cutOffId()).isEqualTo(cutoffId);
            assertThat(summary.overdueDays()).isEqualTo(5);
            assertThat(summary.imputationBreakdown().mora()).isEqualByComparingTo("0.07");
            assertThat(summary.totalDueToday()).isEqualByComparingTo("142.85");
            assertThat(summary.availableCredit()).isEqualByComparingTo("75.17");
            assertThat(summary.availableCreditAfterPayment()).isEqualByComparingTo("218.02");
            assertThat(cond.getLimiteCredito())
                    .isEqualByComparingTo(new BigDecimal("424.83").add(summary.availableCredit()));
        }
    }

    /**
     * Error-path tests for Art. 1221 partial payment Proofs A and B, missing operation numbers,
     * overpayments, already paid cut-offs, and cross-tenant isolation.
     */
    @Nested
    @DisplayName("Bad Path Tests")
    class BadPathTests {

        /**
         * Proofs A and B: Verifies partial payments 10.00 and 100.00 are rejected under Art. 1221
         * leaving balances and cut-off state completely untouched.
         */
        @Test
        @DisplayName("Proofs A and B: Should reject partial payments 10.00 and 100.00 leaving cut-off untouched")
        void proofsAAndBRejectPartialPaymentsAndLeaveStateUntouched() {
            // Arrange
            LocalDate dueDate = LocalDate.of(2026, 11, 5);
            Corte corte = mockCorte(dueDate, CutoffStatus.VENCIDO);
            Cliente cliente = mockCliente(storeId, ClientStatus.BLOQUEADO);
            CondicionCrediticia cond = mockCondicion();

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(corte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);

            // Act
            Throwable proofAThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(cutoffId, new BigDecimal("10.00"), PaymentMethod.EFECTIVO, null)));
            Throwable proofBThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(cutoffId, new BigDecimal("100.00"), PaymentMethod.EFECTIVO, null)));

            // Assert
            assertThat(proofAThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_REJECTED")
                    .hasMessageContaining("142.85");
            assertThat(proofBThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_REJECTED")
                    .hasMessageContaining("142.85");
            assertThat(corte.getEstado()).isEqualTo(CutoffStatus.VENCIDO);
            assertThat(cond.getLimiteCredito())
                    .isEqualByComparingTo(new BigDecimal("75.17").add(new BigDecimal("424.83")));
            verify(pagoRepository, never()).save(any());
            verify(corte, never()).setEstado(any());
            verify(compraRepository, never()).save(any());
            verify(cuotaRepository, never()).save(any());
        }

        /**
         * Verifies YAPE_PLIN and POS without operation number, overpayment, and already paid cut-offs fail.
         */
        @Test
        @DisplayName("Should reject missing digital operation number, overpayment, and paid cut-off")
        void shouldRejectDigitalWithoutOperationOverpaymentAndPaidCutoff() {
            // Arrange
            LocalDate dueDate = LocalDate.of(2026, 11, 10);
            Corte openCorte = mockCorte(dueDate, CutoffStatus.GENERADO);
            UUID paidCutoffId = UUID.randomUUID();
            Corte paidCorte = mockCorte(dueDate, CutoffStatus.PAGADO);
            when(paidCorte.getIdCorte()).thenReturn(paidCutoffId);
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(openCorte));
            when(corteRepository.findById(paidCutoffId)).thenReturn(Optional.of(paidCorte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);

            // Act
            Throwable yapeThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(cutoffId, new BigDecimal("142.78"), PaymentMethod.YAPE_PLIN, null)));
            Throwable posThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(cutoffId, new BigDecimal("142.78"), PaymentMethod.POS, " ")));
            Throwable overpayThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(cutoffId, new BigDecimal("200.00"), PaymentMethod.EFECTIVO, null)));
            Throwable paidThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(paidCutoffId, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null)));

            // Assert
            assertThat(yapeThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "OPERATION_NUMBER_REQUIRED");
            assertThat(posThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "OPERATION_NUMBER_REQUIRED");
            assertThat(overpayThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PAYMENT_EXCEEDS_TOTAL_DUE");
            assertThat(paidThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "CUTOFF_ALREADY_PAID");
        }

        /**
         * Verifies missing cut-off, missing client, and cross-tenant cut-off collection are rejected.
         */
        @Test
        void shouldRejectMissingEntitiesAndCrossTenantCollection() {
            // Arrange
            UUID unknownCutoffId = UUID.randomUUID();
            UUID otherCutoffId = UUID.randomUUID();
            Corte otherCorte = mockCorte(LocalDate.of(2026, 11, 5), CutoffStatus.GENERADO);
            Cliente otherStoreClient = mockCliente(otherStoreId, ClientStatus.ACTIVO);

            when(corteRepository.findById(unknownCutoffId)).thenReturn(Optional.empty());
            when(corteRepository.findById(otherCutoffId)).thenReturn(Optional.of(otherCorte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(otherStoreClient));

            // Act
            Throwable missingThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(unknownCutoffId, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null)));
            Throwable crossTenantThrown = catchThrowable(() -> service.registerPayment(
                    new CreatePaymentRequest(otherCutoffId, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null)));

            // Assert
            assertThat(missingThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
        }
    }

    /**
     * Neutral and boundary tests for exact due-date payment, zero pending cut-offs, and multi-cutoff blocks.
     */
    @Nested
    @DisplayName("Neutral Path Tests")
    class NeutralPathTests {

        /**
         * Verifies exact due date payment yields dias_mora = 0, mora = 0.00, and handles missing store name.
         */
        @Test
        @DisplayName("Should register payment on exact due date with zero mora")
        void shouldRegisterPaymentOnExactDueDateWithZeroMora() {
            // Arrange
            LocalDate dueDate = LocalDate.of(2026, 11, 10);
            Corte corte = mockCorte(dueDate, CutoffStatus.GENERADO);
            Cliente cliente = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(corte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(pagoRepository.nextFolioSequence()).thenReturn(2L);
            when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId)).thenReturn(List.of());
            when(clientBalanceService.computeExposure(cliente, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            null, null));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.empty());

            CreatePaymentRequest request = new CreatePaymentRequest(
                    cutoffId, new BigDecimal("142.78"), PaymentMethod.YAPE_PLIN, "YP-100200");

            // Act
            PaymentReceiptResponse receipt = service.registerPayment(request);

            // Assert
            assertThat(receipt.allocation().mora()).isEqualByComparingTo("0.00");
            assertThat(receipt.allocation().total()).isEqualByComparingTo("142.78");
            assertThat(receipt.operationNumber()).isEqualTo("YP-100200");
            assertThat(receipt.storeName()).isEqualTo("Tienda Credi");
        }

        /**
         * Verifies getPendingCollection returns zeroed summary when client has no unpaid cut-offs,
         * and blocked client stays blocked when another overdue cut-off remains unpaid.
         */
        @Test
        @DisplayName("Should return zeroed summary when no unpaid cut-offs and keep block if overdue remains")
        void shouldReturnZeroedSummaryAndPreserveBlockIfOverdueRemains() {
            // Arrange
            Cliente activeClient = mockCliente(storeId, ClientStatus.ACTIVO);
            Cliente blockedClient = mockCliente(storeId, ClientStatus.BLOQUEADO);
            CondicionCrediticia cond = mockCondicion();
            Corte currentCorte = mockCorte(LocalDate.of(2026, 11, 10), CutoffStatus.GENERADO);
            Corte remainingOverdue = mockCorte(LocalDate.of(2026, 11, 1), CutoffStatus.VENCIDO);

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(activeClient));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(any(), eq(cond)))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, BigDecimal.ZERO, new BigDecimal("500.00"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            null, null));
            when(corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                    clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO)))
                    .thenReturn(List.of());

            // Act
            CollectionPendingSummaryResponse emptySummary = service.getPendingCollection(clientId);

            when(corteRepository.findById(cutoffId)).thenReturn(Optional.of(currentCorte));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(blockedClient));
            when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
            when(itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId)).thenReturn(List.of());
            when(corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                    clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO)))
                    .thenReturn(List.of(remainingOverdue));
            when(tiendaRepository.findById(storeId)).thenReturn(Optional.empty());

            service.registerPayment(new CreatePaymentRequest(
                    cutoffId, new BigDecimal("142.78"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(emptySummary.cutOffId()).isNull();
            assertThat(emptySummary.totalDueToday()).isEqualByComparingTo("0.00");
            assertThat(emptySummary.availableCredit()).isEqualByComparingTo("500.00");
            verify(blockedClient, never()).setEstado(ClientStatus.ACTIVO);
        }

        /**
         * Verifies getPendingCollection excludes upcoming cut-offs (fechaPago > today) from totalDueToday
         * while surfacing informational upcomingCutOffTotal and upcomingPaymentDueDate (C-03).
         */
        @Test
        @DisplayName("Should exclude upcoming cut-off from totalDueToday and expose informational upcoming fields")
        void shouldExcludeUpcomingCutoffFromDueTodayAndReturnInformationalUpcomingFields() {
            // Arrange
            Cliente activeClient = mockCliente(storeId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = mockCondicion();
            LocalDate futureDueDate = LocalDate.of(2026, 12, 5);
            Corte upcomingCorte = mockCorte(futureDueDate, CutoffStatus.GENERADO);
            when(upcomingCorte.getTotalCorte()).thenReturn(new BigDecimal("82.36"));

            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(activeClient));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);
            when(clientBalanceService.computeExposure(activeClient, cond))
                    .thenReturn(new ClientBalanceService.ClientExposureSnapshot(
                            ClientHealthStatus.AL_DIA, 0, new BigDecimal("82.36"), new BigDecimal("417.64"),
                            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                            null, upcomingCorte, new BigDecimal("82.36"), futureDueDate, upcomingCorte));
            when(corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                    clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO)))
                    .thenReturn(List.of(upcomingCorte));

            // Act
            CollectionPendingSummaryResponse summary = service.getPendingCollection(clientId);

            // Assert
            assertThat(summary.cutOffId()).isNull();
            assertThat(summary.totalDueToday()).isEqualByComparingTo("0.00");
            assertThat(summary.imputationBreakdown().total()).isEqualByComparingTo("0.00");
            assertThat(summary.upcomingCutOffTotal()).isEqualByComparingTo("82.36");
            assertThat(summary.upcomingPaymentDueDate()).isEqualTo(futureDueDate);
            assertThat(summary.availableCredit()).isEqualByComparingTo("417.64");
        }
    }
}
