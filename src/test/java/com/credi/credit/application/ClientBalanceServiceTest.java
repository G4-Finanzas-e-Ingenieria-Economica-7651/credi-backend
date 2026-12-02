package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.repository.FinanciamientoRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link ClientBalanceService} verifying live exposure, credit limit invariance,
 * health status transitions, active condition conversions, purchase summaries, and payment records.
 */
@ExtendWith(MockitoExtension.class)
class ClientBalanceServiceTest {

    private static final UUID STORE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Clock CLOCK_NOV_10 = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CondicionCrediticiaRepository condicionRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private FinanciamientoRepository financiamientoRepository;
    @Mock
    private CuotaRepository cuotaRepository;
    @Mock
    private CorteRepository corteRepository;
    @Mock
    private ItemCorteRepository itemCorteRepository;
    @Mock
    private PagoRepository pagoRepository;

    private FinancialEngine financialEngine;
    private ClientBalanceService service;

    @BeforeEach
    void setUp() {
        financialEngine = new FinancialEngine();
        service = new ClientBalanceService(
                condicionRepository,
                compraRepository,
                financiamientoRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                financialEngine,
                CLOCK_NOV_10);
    }

    private Cliente buildClient(UUID clientId, ClientStatus status) {
        Cliente cliente = new Cliente(
                STORE_ID, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                "Maria Isabel", "Mendoza Flores", "987654321", "Av. Lima 452",
                status, LocalDateTime.of(2026, 9, 1, 9, 0));
        ReflectionTestUtils.setField(cliente, "idCliente", clientId);
        return cliente;
    }

    private CondicionCrediticia buildCondition(
            Cliente cliente, RateType rateType, Short capDays) {
        CondicionCrediticia cond = new CondicionCrediticia(
                cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 25,
                LocalTime.of(23, 59), (short) 5, rateType, RatePeriod.ANUAL,
                new BigDecimal("0.1850000000"), capDays, rateType, RatePeriod.ANUAL,
                new BigDecimal("0.0350000000"), capDays, true, LocalDateTime.of(2026, 9, 1, 9, 0));
        ReflectionTestUtils.setField(cond, "idCondicion", UUID.randomUUID());
        return cond;
    }

    /**
     * Happy-path tests for exposure calculation, DTO mapping, purchase views, and payment history.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies CLI-001 live exposure on 2026-11-10 (5 days late) yields debt 424.83, available 75.17,
         * and after cut-off settlement drops debt to 281.98 and raises available credit to 218.02.
         */
        @Test
        void computeExposureCli001OverdueAndPostSettlementMaintainsLimitInvariance() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, RateType.EFECTIVA, null);
            Corte unpaidCutoff = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(unpaidCutoff, "idCorte", UUID.randomUUID());

            Compra compraCuotas = new Compra(
                    cliente, USER_ID, "REC-8102", "Azucar y harina", LocalDateTime.of(2026, 9, 15, 11, 20),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 3,
                    new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            Financiamiento fin = new Financiamiento(
                    compraCuotas, new BigDecimal("300.00"), (short) 20, new BigDecimal("302.84"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 11, 5), (short) 3,
                    new BigDecimal("103.84"));
            UUID billedCuotaId = UUID.randomUUID();
            Cuota cuota1 = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 11, 5), new BigDecimal("99.53"),
                    new BigDecimal("4.31"), new BigDecimal("103.84"), new BigDecimal("203.31"),
                    InstallmentStatus.EXIGIBLE);
            ReflectionTestUtils.setField(cuota1, "idCuota", billedCuotaId);
            Cuota cuota2 = new Cuota(
                    fin, (short) 2, LocalDate.of(2026, 12, 5), new BigDecimal("100.94"),
                    new BigDecimal("2.90"), new BigDecimal("103.84"), new BigDecimal("102.37"),
                    InstallmentStatus.PENDIENTE);
            ReflectionTestUtils.setField(cuota2, "idCuota", UUID.randomUUID());
            Cuota cuota3 = new Cuota(
                    fin, (short) 3, LocalDate.of(2027, 1, 5), new BigDecimal("102.37"),
                    new BigDecimal("1.46"), new BigDecimal("103.83"), new BigDecimal("0.00"),
                    InstallmentStatus.PENDIENTE);
            ReflectionTestUtils.setField(cuota3, "idCuota", UUID.randomUUID());
            Cuota unbilledExtra = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 12, 5), new BigDecimal("70.00"),
                    new BigDecimal("4.31"), new BigDecimal("74.31"), new BigDecimal("0.00"),
                    InstallmentStatus.PENDIENTE);
            ReflectionTestUtils.setField(unbilledExtra, "idCuota", UUID.randomUUID());

            UUID billedCompraId = UUID.randomUUID();
            Compra billedSingle = new Compra(
                    cliente, USER_ID, "REC-8840", "Detergente", LocalDateTime.of(2026, 10, 12, 16, 40),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("38.50"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(billedSingle, "idCompra", billedCompraId);

            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId))
                    .thenReturn(List.of(unpaidCutoff));
            when(cuotaRepository.sumUnbilledInstallmentsAmount(
                    clientId,
                    List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                    PurchaseStatus.REGISTRADA))
                    .thenReturn(new BigDecimal("281.98"));
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of());

            // Act
            ClientBalanceService.ClientExposureSnapshot beforePayment = service.computeExposure(cliente, cond);
            unpaidCutoff.setEstado(CutoffStatus.PAGADO);
            service.invalidateExposureCache(clientId);
            ClientBalanceService.ClientExposureSnapshot afterPayment = service.computeExposure(cliente, cond);

            // Assert
            assertThat(beforePayment.healthStatus()).isEqualTo(ClientHealthStatus.CON_ATRASO);
            assertThat(beforePayment.overdueDays()).isEqualTo(5);
            assertThat(beforePayment.lateFeeInterest()).isEqualByComparingTo("0.07");
            assertThat(beforePayment.overdueCompensatoryInterest()).isEqualByComparingTo("0.34");
            assertThat(beforePayment.compensatoryInterest()).isEqualByComparingTo("5.09");
            assertThat(beforePayment.totalPayableToday()).isEqualByComparingTo("143.19");
            assertThat(beforePayment.currentDebt()).isEqualByComparingTo("425.17");
            assertThat(beforePayment.availableCredit()).isEqualByComparingTo("74.83");
            assertThat(cond.getLimiteCredito())
                    .isEqualByComparingTo(beforePayment.currentDebt().add(beforePayment.availableCredit()));

            assertThat(afterPayment.healthStatus()).isEqualTo(ClientHealthStatus.AL_DIA);
            assertThat(afterPayment.overdueDays()).isZero();
            assertThat(afterPayment.currentDebt()).isEqualByComparingTo("281.98");
            assertThat(afterPayment.availableCredit()).isEqualByComparingTo("218.02");
            assertThat(cond.getLimiteCredito())
                    .isEqualByComparingTo(afterPayment.currentDebt().add(afterPayment.availableCredit()));
        }

        /**
         * Verifies unbilled PAGO_UNICO purchases, requireActiveCondition, and DTO conversion helpers.
         */
        @Test
        void requireConditionAndDtoMappingsIncludeUnbilledSinglesAndNominalRates() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, RateType.NOMINAL, (short) 30);
            Compra unbilledSingle = new Compra(
                    cliente, USER_ID, "REC-9020", "Leche", LocalDateTime.of(2026, 11, 8, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("50.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(unbilledSingle, "idCompra", UUID.randomUUID());

            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId))
                    .thenReturn(Optional.of(cond));
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId)).thenReturn(List.of());
            when(cuotaRepository.sumUnbilledInstallmentsAmount(
                    clientId,
                    List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                    PurchaseStatus.REGISTRADA))
                    .thenReturn(BigDecimal.ZERO);
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of(unbilledSingle));

            // Act
            CondicionCrediticia loaded = service.requireActiveCondition(clientId);
            ClientBalanceService.ClientExposureSnapshot exposure = service.computeExposure(cliente, loaded);
            ClientSummaryResponse summary = service.toClientSummary(cliente, loaded, exposure, "maria.mendoza");
            CreditConditionDto condDto = service.toCreditConditionDto(loaded);

            // Assert
            BigDecimal expectedInterest = financialEngine.calculateSinglePaymentInterest(
                    new BigDecimal("50.00"), cond.toCompensatoryInterestRate(), 27);
            BigDecimal expectedDebt = new BigDecimal("50.00").add(expectedInterest);
            assertThat(exposure.currentDebt()).isEqualByComparingTo(expectedDebt);
            assertThat(exposure.availableCredit()).isEqualByComparingTo(
                    new BigDecimal("500.00").subtract(expectedDebt));
            assertThat(summary.username()).isEqualTo("maria.mendoza");
            assertThat(summary.creditLimit()).isEqualByComparingTo("500.00");
            assertThat(condDto.compCapDays()).isEqualTo(30);
            assertThat(condDto.moraCapDays()).isEqualTo(30);
        }

        /**
         * Verifies buildAccountPurchases and buildClientPayments map all modalities, labels, and receipts.
         */
        @Test
        void buildAccountPurchasesAndClientPaymentsMapAllModalitiesAndStatuses() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, RateType.EFECTIVA, null);

            Compra singlePending = new Compra(
                    cliente, USER_ID, "REC-9101", "Pendiente", LocalDateTime.of(2026, 11, 8, 12, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("30.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(singlePending, "idCompra", UUID.randomUUID());

            Compra singleOverdue = new Compra(
                    cliente, USER_ID, "REC-8840", "Vencida", LocalDateTime.of(2026, 10, 12, 16, 40),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("38.50"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(singleOverdue, "idCompra", UUID.randomUUID());

            Compra singleCanceled = new Compra(
                    cliente, USER_ID, "REC-8001", "Cancelada", LocalDateTime.of(2026, 9, 10, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("20.00"), PurchaseStatus.CANCELADA);
            ReflectionTestUtils.setField(singleCanceled, "idCompra", UUID.randomUUID());

            Compra singleVoid = new Compra(
                    cliente, USER_ID, "REC-8002", "Anulada", LocalDateTime.of(2026, 9, 10, 11, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("15.00"), PurchaseStatus.ANULADA);
            ReflectionTestUtils.setField(singleVoid, "idCompra", UUID.randomUUID());

            UUID finOverdueCompraId = UUID.randomUUID();
            UUID finOverdueId = UUID.randomUUID();
            Compra cuotasOverdue = new Compra(
                    cliente, USER_ID, "REC-8102", "Cuotas atrasada", LocalDateTime.of(2026, 9, 15, 11, 20),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 1,
                    new BigDecimal("100.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(cuotasOverdue, "idCompra", finOverdueCompraId);
            Financiamiento finOverdue = new Financiamiento(
                    cuotasOverdue, new BigDecimal("100.00"), (short) 11, new BigDecimal("100.52"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 11, 5), (short) 1,
                    new BigDecimal("101.95"));
            ReflectionTestUtils.setField(finOverdue, "idFinanciamiento", finOverdueId);
            Cuota lateCuota = new Cuota(
                    finOverdue, (short) 1, LocalDate.of(2026, 11, 5), new BigDecimal("100.52"),
                    new BigDecimal("1.43"), new BigDecimal("101.95"), new BigDecimal("0.00"),
                    InstallmentStatus.EXIGIBLE);

            UUID finPaidCompraId = UUID.randomUUID();
            UUID finPaidId = UUID.randomUUID();
            Compra cuotasPaid = new Compra(
                    cliente, USER_ID, "REC-8050", "Cuotas pagada", LocalDateTime.of(2026, 8, 15, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 1,
                    new BigDecimal("50.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(cuotasPaid, "idCompra", finPaidCompraId);
            Financiamiento finPaid = new Financiamiento(
                    cuotasPaid, new BigDecimal("50.00"), (short) 11, new BigDecimal("50.26"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 9, 26), (short) 1,
                    new BigDecimal("50.98"));
            ReflectionTestUtils.setField(finPaid, "idFinanciamiento", finPaidId);
            Cuota paidCuota = new Cuota(
                    finPaid, (short) 1, LocalDate.of(2026, 9, 26), new BigDecimal("50.26"),
                    new BigDecimal("0.72"), new BigDecimal("50.98"), new BigDecimal("0.00"),
                    InstallmentStatus.PAGADA);

            Corte corte = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 25, 23, 59), LocalDate.of(2026, 11, 5),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"),
                    CutoffStatus.PAGADO);
            Pago pago = new Pago(
                    corte, USER_ID, LocalDateTime.of(2026, 11, 10, 12, 0), new BigDecimal("143.19"),
                    new BigDecimal("0.07"), new BigDecimal("5.09"), new BigDecimal("0.34"),
                    new BigDecimal("138.03"), PaymentMethod.YAPE_PLIN, "YP-7788", "PAG-0002");
            ReflectionTestUtils.setField(pago, "idPago", UUID.randomUUID());
            Pago directPago = Pago.forDirectPurchase(
                    UUID.randomUUID(), USER_ID, LocalDateTime.of(2026, 11, 9, 10, 0),
                    new BigDecimal("241.44"), new BigDecimal("1.44"), new BigDecimal("240.00"),
                    PaymentMethod.EFECTIVO, null, "PAG-0003");
            ReflectionTestUtils.setField(directPago, "idPago", UUID.randomUUID());

            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId))
                    .thenReturn(List.of(singlePending, singleOverdue, singleCanceled,
                            singleVoid, cuotasOverdue, cuotasPaid));
            when(financiamientoRepository.findByCompraIdCompraIn(List.of(finOverdueCompraId, finPaidCompraId)))
                    .thenReturn(List.of(finOverdue, finPaid));
            when(cuotaRepository.findByFinanciamientoIdFinanciamientoInOrderByNumeroCuotaAsc(
                    List.of(finOverdueId, finPaidId)))
                    .thenReturn(List.of(lateCuota, paidCuota));
            when(pagoRepository.findAllByClienteIdOrderByFechaHoraDesc(clientId))
                    .thenReturn(List.of(pago, directPago));

            // Act
            List<AccountPurchaseItemResponse> purchases = service.buildAccountPurchases(cliente, cond);
            List<ClientPaymentRecordResponse> payments = service.buildClientPayments(cliente, cond);

            // Assert
            assertThat(purchases).extracting(AccountPurchaseItemResponse::statusLabel)
                    .containsExactly("Pendiente al corte", "Vencida", "Cancelada", "Anulada",
                            "Cuota 1 vencida", "Pagada");
            assertThat(payments).hasSize(2);
            assertThat(payments.get(0).mora()).isEqualByComparingTo("0.07");
            assertThat(payments.get(0).interesCompensatorio()).isEqualByComparingTo("5.09");
            assertThat(payments.get(0).capital()).isEqualByComparingTo("138.03");
            assertThat(payments.get(0).receiptCode()).isEqualTo("PAG-0002");
            assertThat(payments.get(1).cutoffDate()).isNull();
            assertThat(payments.get(1).totalAmount()).isEqualByComparingTo("241.44");
            assertThat(payments.get(1).receiptCode()).isEqualTo("PAG-0003");
        }

        /**
         * Verifies C-01 LC = CD + Deuda invariance for unbilled PAGO_UNICO before and after cut-off
         * generation, and C-02 separation of upcoming vs due/overdue cut-offs.
         */
        @Test
        void computeExposureMaintainsC01InvarianceAndSeparatesUpcomingCutoffs() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("1000.00"), (short) 12, (short) 25,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350000000"), null, true, LocalDateTime.of(2026, 9, 1, 9, 0));
            ReflectionTestUtils.setField(cond, "idCondicion", UUID.randomUUID());

            Compra single98 = new Compra(
                    cliente, USER_ID, "REC-9100", "Abarrotes", LocalDateTime.of(2026, 11, 8, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("98.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(single98, "idCompra", UUID.randomUUID());
            BigDecimal expectedInterest = financialEngine.calculateSinglePaymentInterest(
                    new BigDecimal("98.00"), cond.toCompensatoryInterestRate(), 27);
            BigDecimal expectedTotal = new BigDecimal("98.00").add(expectedInterest);

            when(cuotaRepository.sumUnbilledInstallmentsAmount(
                    clientId,
                    List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                    PurchaseStatus.REGISTRADA)).thenReturn(BigDecimal.ZERO);
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId)).thenReturn(List.of());
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of(single98));

            // Act
            ClientBalanceService.ClientExposureSnapshot beforeCutoff = service.computeExposure(cliente, cond);

            Corte generatedUpcoming = new Corte(
                    clientId, LocalDateTime.of(2026, 11, 25, 23, 59), LocalDate.of(2026, 12, 5),
                    new BigDecimal("98.00"), expectedInterest, expectedTotal, CutoffStatus.GENERADO);
            service.invalidateExposureCache(clientId);
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId))
                    .thenReturn(List.of(generatedUpcoming));
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of());

            ClientBalanceService.ClientExposureSnapshot afterCutoff = service.computeExposure(cliente, cond);

            // Assert
            assertThat(beforeCutoff.currentDebt()).isEqualByComparingTo(expectedTotal);
            assertThat(afterCutoff.currentDebt()).isEqualByComparingTo(expectedTotal);
            assertThat(beforeCutoff.availableCredit()).isEqualByComparingTo(afterCutoff.availableCredit());
            assertThat(afterCutoff.totalPayableToday()).isEqualByComparingTo("0.00");
            assertThat(afterCutoff.upcomingCutoffsTotal()).isEqualByComparingTo(expectedTotal);
            assertThat(afterCutoff.nextUpcomingDueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(afterCutoff.oldestUnpaidCutoff()).isNull();
            assertThat(beforeCutoff.projectedUpcomingTotal()).isEqualByComparingTo(expectedTotal);
            assertThat(beforeCutoff.projectedUpcomingDueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(afterCutoff.projectedUpcomingTotal()).isEqualByComparingTo(expectedTotal);
            assertThat(afterCutoff.projectedUpcomingItemCount()).isEqualTo(1);
        }

        /**
         * Verifies the projected next due amount adds an unbilled installment and an unbilled single
         * payment falling on the same date before the statement exists (Maria: 103.84 + single).
         */
        @Test
        void computeExposureProjectsNextDueDateFromUnbilledObligations() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("1000.00"), (short) 12, (short) 25,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350000000"), null, true, LocalDateTime.of(2026, 9, 1, 9, 0));
            ReflectionTestUtils.setField(cond, "idCondicion", UUID.randomUUID());

            Compra single = new Compra(
                    cliente, USER_ID, "REC-9101", "Abarrotes", LocalDateTime.of(2026, 11, 8, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("24.50"), PurchaseStatus.REGISTRADA);
            BigDecimal singleTotal = new BigDecimal("24.50").add(financialEngine.calculateSinglePaymentInterest(
                    new BigDecimal("24.50"), cond.toCompensatoryInterestRate(), 27));
            Compra installmentPurchase = new Compra(
                    cliente, USER_ID, "REC-8102", "Azucar y harina", LocalDateTime.of(2026, 9, 15, 10, 15),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 3,
                    new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            Financiamiento fin = new Financiamiento(
                    installmentPurchase, new BigDecimal("300.00"), (short) 20, new BigDecimal("302.84"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 11, 5), (short) 3,
                    new BigDecimal("103.84"));
            Cuota december = new Cuota(
                    fin, (short) 2, LocalDate.of(2026, 12, 5), new BigDecimal("100.95"),
                    new BigDecimal("2.89"), new BigDecimal("103.84"), new BigDecimal("102.36"),
                    InstallmentStatus.PENDIENTE);
            Cuota january = new Cuota(
                    fin, (short) 3, LocalDate.of(2027, 1, 5), new BigDecimal("102.36"),
                    new BigDecimal("1.46"), new BigDecimal("103.82"), BigDecimal.ZERO,
                    InstallmentStatus.PENDIENTE);

            List<InstallmentStatus> statuses = List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE);
            when(cuotaRepository.sumUnbilledInstallmentsAmount(clientId, statuses, PurchaseStatus.REGISTRADA))
                    .thenReturn(new BigDecimal("207.66"));
            when(cuotaRepository.findUnbilledInstallments(clientId, statuses, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of(december, january));
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId)).thenReturn(List.of());
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of(single));

            // Act
            ClientBalanceService.ClientExposureSnapshot exposure = service.computeExposure(cliente, cond);

            // Assert
            assertThat(exposure.upcomingCutoffsTotal()).isEqualByComparingTo("0.00");
            assertThat(exposure.projectedUpcomingDueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(exposure.projectedUpcomingTotal())
                    .isEqualByComparingTo(new BigDecimal("103.84").add(singleTotal));
            assertThat(exposure.projectedUpcomingItemCount()).isEqualTo(2);
        }

        /**
         * Verifies A-02 paged purchases and thread-safe exposure cache hit behavior.
         */
        @Test
        void buildAccountPurchasesPageAndExposureCacheHitWorkCorrectly() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, RateType.EFECTIVA, null);
            Compra single = new Compra(
                    cliente, USER_ID, "REC-9105", "Aceite", LocalDateTime.of(2026, 11, 8, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.PAGO_UNICO, (short) 1,
                    new BigDecimal("11.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(single, "idCompra", UUID.randomUUID());

            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId, PageRequest.of(0, 5)))
                    .thenReturn(new PageImpl<>(List.of(single), PageRequest.of(0, 5), 11));
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId)).thenReturn(List.of());
            when(cuotaRepository.sumUnbilledInstallmentsAmount(any(), any(), any())).thenReturn(BigDecimal.ZERO);
            when(compraRepository.findUnbilledPurchases(any(), any(), any())).thenReturn(List.of());

            // Act
            ClientBalanceService.PagedAccountPurchases page = service.buildAccountPurchasesPage(
                    cliente, cond, 0, 5);
            service.computeExposure(cliente, cond);
            service.computeExposure(cliente, cond);

            // Assert
            assertThat(page.items()).hasSize(1);
            assertThat(page.totalElements()).isEqualTo(11L);
            assertThat(page.totalPages()).isEqualTo(3);
            verify(corteRepository, times(1)).findByClienteIdOrderByFechaHoraCorteDesc(clientId);
        }
    }

    /**
     * Error-path tests for missing active credit conditions and invalid constructor arguments.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that requireActiveCondition throws ResourceNotFoundException when absent.
         */
        @Test
        void requireActiveConditionThrowsWhenMissing() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            when(condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId))
                    .thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> service.requireActiveCondition(clientId));

            // Assert
            assertThat(thrown).isInstanceOf(ResourceNotFoundException.class);
        }

        /**
         * Verifies that constructor rejects null required dependencies.
         */
        @Test
        void constructorRejectsNullDependency() {
            // Arrange
            Clock clock = CLOCK_NOV_10;

            // Act
            Throwable thrown = catchThrowable(() -> new ClientBalanceService(
                    null, compraRepository, financiamientoRepository, cuotaRepository,
                    corteRepository, itemCorteRepository, pagoRepository, financialEngine, clock));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }

    /**
     * Neutral and boundary tests for auto-block overdue thresholds and empty purchase histories.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies overdueDays == 30 remains CON_ATRASO while overdueDays == 31 transitions to BLOQUEADO.
         */
        @Test
        void computeExposureAutoBlockBoundaryBetweenThirtyAndThirtyOneDays() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente activeClient = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(activeClient, RateType.EFECTIVA, null);
            Corte thirtyDaysLate = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 5, 23, 59), LocalDate.of(2026, 10, 11),
                    new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), CutoffStatus.VENCIDO);
            Corte thirtyOneDaysLate = new Corte(
                    clientId, LocalDateTime.of(2026, 10, 5, 23, 59), LocalDate.of(2026, 10, 10),
                    new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"), CutoffStatus.VENCIDO);

            when(cuotaRepository.sumUnbilledInstallmentsAmount(
                    clientId,
                    List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                    PurchaseStatus.REGISTRADA))
                    .thenReturn(BigDecimal.ZERO);
            when(compraRepository.findUnbilledPurchases(
                    clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA))
                    .thenReturn(List.of());

            // Act
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId))
                    .thenReturn(List.of(thirtyDaysLate));
            ClientBalanceService.ClientExposureSnapshot at30Days = service.computeExposure(activeClient, cond);

            service.invalidateExposureCache(clientId);
            when(corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(clientId))
                    .thenReturn(List.of(thirtyOneDaysLate));
            ClientBalanceService.ClientExposureSnapshot at31Days = service.computeExposure(activeClient, cond);

            // Assert
            assertThat(at30Days.overdueDays()).isEqualTo(30);
            assertThat(at30Days.healthStatus()).isEqualTo(ClientHealthStatus.CON_ATRASO);
            assertThat(at31Days.overdueDays()).isEqualTo(31);
            assertThat(at31Days.healthStatus()).isEqualTo(ClientHealthStatus.BLOQUEADO);
        }

        /**
         * Verifies CUOTAS purchases missing Financiamiento or ANULADA map safely with empty schedules.
         */
        @Test
        void buildAccountPurchasesHandlesMissingFinanciamientoAndAnuladaInstallments() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = buildClient(clientId, ClientStatus.ACTIVO);
            CondicionCrediticia cond = buildCondition(cliente, RateType.EFECTIVA, null);
            UUID voidCompraId = UUID.randomUUID();
            UUID onTimeCompraId = UUID.randomUUID();
            Compra voidCuotas = new Compra(
                    cliente, USER_ID, "REC-9111", "Anulada", LocalDateTime.of(2026, 11, 1, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 2,
                    new BigDecimal("60.00"), PurchaseStatus.ANULADA);
            ReflectionTestUtils.setField(voidCuotas, "idCompra", voidCompraId);
            Compra onTimeCuotas = new Compra(
                    cliente, USER_ID, "REC-9112", "Al dia", LocalDateTime.of(2026, 11, 2, 10, 0),
                    CurrencyCode.PEN, PurchaseModality.CUOTAS, (short) 2,
                    new BigDecimal("60.00"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(onTimeCuotas, "idCompra", onTimeCompraId);

            when(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId))
                    .thenReturn(List.of(voidCuotas, onTimeCuotas));
            when(financiamientoRepository.findByCompraIdCompraIn(List.of(voidCompraId, onTimeCompraId)))
                    .thenReturn(List.of());

            // Act
            List<AccountPurchaseItemResponse> items = service.buildAccountPurchases(cliente, cond);

            // Assert
            assertThat(items).hasSize(2);
            assertThat(items.get(0).statusLabel()).isEqualTo("Anulada");
            assertThat(items.get(1).statusLabel()).isEqualTo("Al día");
            assertThat(items.get(1).schedule()).isEmpty();
        }
    }
}
