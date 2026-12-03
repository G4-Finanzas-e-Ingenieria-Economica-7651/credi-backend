package com.credi.credit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.PaymentMethod;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.service.PaymentAllocationResult;
import com.credi.billing.domain.service.PaymentAllocationService;
import com.credi.credit.application.CutoffOverdueCalculator;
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
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Verifies exact Prof. Senmache SI642 financial mathematics across classroom and expo personas
 * without altering production formula code.
 */
class SenmacheCasesVerificationTest {

    private static final UUID STORE_ID = UUID.fromString("11111111-1111-4111-8111-000000000001");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-4222-8222-000000000002");

    private final FinancialEngine engine = new FinancialEngine();
    private final PaymentAllocationService allocationService = new PaymentAllocationService();

    private Cliente buildClient(String code, String dni) {
        Cliente cliente = new Cliente(
                STORE_ID, null, code, DocumentType.DNI, dni,
                "Test", "Client", "+51 987 654 321", null, ClientStatus.ACTIVO,
                LocalDateTime.of(2026, 9, 1, 9, 0));
        ReflectionTestUtils.setField(cliente, "idCliente", UUID.randomUUID());
        return cliente;
    }

    /**
     * Positive-path formula verification across Prof. Senmache's reference cases.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies Prof. Senmache's other-group case: S/ 136.00, TEA 30%, mora TEA 15%,
         * 13/11 -> 26/11 (13 days) -> 01/12 (5 days late, 18 days total).
         */
        @Test
        void verifiesSenmacheOtherGroupCase136SolesTea30Mora15() {
            // Arrange
            LocalDate purchaseDate = LocalDate.of(2026, 11, 13);
            LocalDate dueDate = LocalDate.of(2026, 11, 26);
            LocalDate paymentDate = LocalDate.of(2026, 12, 1);
            InterestRate compRate = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.30"), null);
            InterestRate moraRate = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.15"), null);
            BigDecimal principal = new BigDecimal("136.00");

            // Act
            BigDecimal origComp = engine.calculateSinglePaymentInterest(principal, compRate, 13);
            BigDecimal totalCorte = principal.add(origComp).setScale(2, RoundingMode.HALF_UP);
            BigDecimal overdueComp = engine.calculateSinglePurchaseOverdueCompensatory(
                    principal, origComp, compRate, purchaseDate, dueDate, paymentDate);
            BigDecimal mora = engine.calculateMoratoryInterest(totalCorte, moraRate, dueDate, paymentDate);
            BigDecimal totalDue = totalCorte.add(overdueComp).add(mora).setScale(2, RoundingMode.HALF_UP);

            Corte corte = new Corte(
                    UUID.randomUUID(), dueDate.minusDays(5).atTime(23, 59), dueDate,
                    principal, origComp, totalCorte, CutoffStatus.VENCIDO);
            PaymentAllocationResult allocation = allocationService.allocatePayment(
                    corte, mora, overdueComp, totalDue, PaymentMethod.EFECTIVO, null);

            // Assert
            assertThat(origComp).isEqualByComparingTo("1.29");
            assertThat(totalCorte).isEqualByComparingTo("137.29");
            assertThat(overdueComp).isEqualByComparingTo("0.51");
            assertThat(mora).isEqualByComparingTo("0.27");
            assertThat(totalDue).isEqualByComparingTo("138.07");
            assertThat(allocation.moratoryInterestAllocated()).isEqualByComparingTo("0.27");
            assertThat(allocation.compensatoryInterestAllocated()).isEqualByComparingTo("1.80");
            assertThat(allocation.capitalAllocated()).isEqualByComparingTo("136.00");
        }

        /**
         * Verifies Maria (CLI-001) 5-day overdue cut-off on 2026-12-03 equals S/ 143.19.
         */
        @Test
        void verifiesMariaCli001OverdueTotal14319() {
            // Arrange
            Cliente maria = buildClient("CLI-001", "72819043");
            CondicionCrediticia cond = new CondicionCrediticia(
                    maria, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 3, (short) 17,
                    LocalTime.of(23, 59), (short) 28, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350"), null, true, LocalDateTime.of(2026, 9, 24, 9, 0));
            UUID corteId = UUID.randomUUID();
            Corte corte = new Corte(
                    maria.getIdCliente(), LocalDateTime.of(2026, 11, 17, 23, 59), LocalDate.of(2026, 11, 28),
                    new BigDecimal("138.03"), new BigDecimal("4.75"), new BigDecimal("142.78"), CutoffStatus.VENCIDO);
            ReflectionTestUtils.setField(corte, "idCorte", corteId);

            UUID compraSingleId = UUID.randomUUID();
            Compra compraSingle = new Compra(
                    maria, USER_ID, "REC-8840", "Detergente, papel y galletas",
                    LocalDateTime.of(2026, 11, 4, 11, 15), CurrencyCode.PEN, PurchaseModality.PAGO_UNICO,
                    (short) 1, new BigDecimal("38.50"), PurchaseStatus.REGISTRADA);
            ReflectionTestUtils.setField(compraSingle, "idCompra", compraSingleId);

            Compra compraCuotas = new Compra(
                    maria, USER_ID, "REC-8102", "Azucar y harina",
                    LocalDateTime.of(2026, 10, 8, 10, 15), CurrencyCode.PEN, PurchaseModality.CUOTAS,
                    (short) 3, new BigDecimal("300.00"), PurchaseStatus.REGISTRADA);
            Financiamiento fin = new Financiamiento(
                    compraCuotas, new BigDecimal("300.00"), (short) 20, new BigDecimal("302.84"),
                    new BigDecimal("0.0142457484"), LocalDate.of(2026, 11, 28), (short) 3, new BigDecimal("103.84"));
            UUID cuotaId = UUID.randomUUID();
            Cuota cuota1 = new Cuota(
                    fin, (short) 1, LocalDate.of(2026, 11, 28),
                    new BigDecimal("99.53"), new BigDecimal("4.31"), new BigDecimal("103.84"),
                    new BigDecimal("203.31"), InstallmentStatus.EXIGIBLE);
            ReflectionTestUtils.setField(cuota1, "idCuota", cuotaId);

            ItemCorte itemCuota = new ItemCorte(
                    corte, null, cuotaId, CutoffItemType.CUOTA,
                    new BigDecimal("99.53"), new BigDecimal("4.31"), new BigDecimal("103.84"));
            ItemCorte itemCompra = new ItemCorte(
                    corte, compraSingleId, null, CutoffItemType.COMPRA,
                    new BigDecimal("38.50"), new BigDecimal("0.44"), new BigDecimal("38.94"));

            ItemCorteRepository itemRepo = mock(ItemCorteRepository.class);
            CompraRepository compraRepo = mock(CompraRepository.class);
            CuotaRepository cuotaRepo = mock(CuotaRepository.class);
            when(itemRepo.findByCorteIdCorteOrderByTipoItemAsc(corteId))
                    .thenReturn(List.of(itemCuota, itemCompra));
            when(compraRepo.findById(compraSingleId)).thenReturn(Optional.of(compraSingle));
            when(cuotaRepo.findById(cuotaId)).thenReturn(Optional.of(cuota1));

            CutoffOverdueCalculator calc = new CutoffOverdueCalculator(itemRepo, compraRepo, cuotaRepo, engine);

            // Act
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval = calc.evaluate(
                    corte, cond, LocalDate.of(2026, 12, 3));

            // Assert
            assertThat(eval.overdueDays()).isEqualTo(5);
            assertThat(eval.overdueCompensatory()).isEqualByComparingTo("0.34");
            assertThat(eval.moratoryInterest()).isEqualByComparingTo("0.07");
            assertThat(eval.totalDue()).isEqualByComparingTo("143.19");
        }

        /**
         * Verifies Elena (CLI-004): early settlement S/ 241.44 vs S/ 245.50 (S/ 4.06 savings),
         * plus 3x S/ 63.49 installment plan and cash-flow TCEA 26.7691901%.
         */
        @Test
        void verifiesElenaCli004EarlySettlementAndInstallmentPlanWithTcea() {
            // Arrange
            InterestRate elenaTna24 = new InterestRate(RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.24"), 1);
            LocalDateTime rec9105Ts = LocalDateTime.of(2026, 11, 24, 10, 30);
            LocalDate today = LocalDate.of(2026, 12, 3);

            // Act
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    rec9105Ts, 17, LocalTime.of(23, 59), 28);
            int elapsedDays = CommercialCalendar.daysBetween(rec9105Ts.toLocalDate(), today);
            int scheduledDays = CommercialCalendar.daysBetween(rec9105Ts.toLocalDate(), cycle.paymentDate());
            BigDecimal accruedInterest = engine.calculateSinglePaymentInterest(
                    new BigDecimal("240.00"), elenaTna24, elapsedDays);
            BigDecimal scheduledInterest = engine.calculateSinglePaymentInterest(
                    new BigDecimal("240.00"), elenaTna24, scheduledDays);
            BigDecimal totalToday = new BigDecimal("240.00").add(accruedInterest);
            BigDecimal totalScheduled = new BigDecimal("240.00").add(scheduledInterest);
            BigDecimal savings = totalScheduled.subtract(totalToday);

            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    new BigDecimal("180.00"), elenaTna24, LocalDateTime.of(2026, 12, 3, 12, 0),
                    17, LocalTime.of(23, 59), 28, 3, true);
            BigDecimal tcea = engine.calculateCashFlowTcea(
                    plan.initialPrincipal(), today, plan.schedule());

            // Assert
            assertThat(elapsedDays).isEqualTo(9);
            assertThat(scheduledDays).isEqualTo(34);
            assertThat(totalToday).isEqualByComparingTo("241.44");
            assertThat(totalScheduled).isEqualByComparingTo("245.50");
            assertThat(savings).isEqualByComparingTo("4.06");

            assertThat(plan.graceDays()).isEqualTo(25);
            assertThat(plan.capitalizedPrincipal()).isEqualByComparingTo("183.02");
            assertThat(plan.constantInstallment()).isEqualByComparingTo("63.49");
            assertThat(plan.schedule()).extracting(InstallmentScheduleRow::totalInstallment)
                    .containsExactly(
                            new BigDecimal("63.49"),
                            new BigDecimal("63.49"),
                            new BigDecimal("63.49"));
            assertThat(tcea.multiply(BigDecimal.valueOf(100)).setScale(7, RoundingMode.HALF_UP))
                    .isEqualByComparingTo("26.7691901");
        }

        /**
         * Verifies Luis (CLI-005) cut-off S/ 128.14 and CLI-002 paid cut-off S/ 251.66 (zero mora).
         */
        @Test
        void verifiesLuisCli005AndCarlosCli002Cases() {
            // Arrange
            InterestRate tea185 = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);

            // Act: Luis (CLI-005)
            BigDecimal int9052 = engine.calculateSinglePaymentInterest(new BigDecimal("72.90"), tea185, 22);
            BigDecimal int9098 = engine.calculateSinglePaymentInterest(new BigDecimal("54.20"), tea185, 11);
            BigDecimal luisTotal = new BigDecimal("72.90").add(int9052)
                    .add(new BigDecimal("54.20")).add(int9098);

            // Act: CLI-002 (250.00, 14 days, paid on due date 2026-11-28)
            BigDecimal cli002Comp = engine.calculateSinglePaymentInterest(new BigDecimal("250.00"), tea185, 14);
            BigDecimal cli002Total = new BigDecimal("250.00").add(cli002Comp);
            Corte cli002Corte = new Corte(
                    UUID.randomUUID(), LocalDateTime.of(2026, 11, 17, 23, 59), LocalDate.of(2026, 11, 28),
                    new BigDecimal("250.00"), cli002Comp, cli002Total, CutoffStatus.GENERADO);
            PaymentAllocationResult cli002Paid = allocationService.allocatePayment(
                    cli002Corte, BigDecimal.ZERO, BigDecimal.ZERO, cli002Total, PaymentMethod.EFECTIVO, null);

            // Assert
            assertThat(int9052).isEqualByComparingTo("0.76");
            assertThat(int9098).isEqualByComparingTo("0.28");
            assertThat(luisTotal).isEqualByComparingTo("128.14");

            assertThat(cli002Comp).isEqualByComparingTo("1.66");
            assertThat(cli002Total).isEqualByComparingTo("251.66");
            assertThat(cli002Paid.moratoryInterestAllocated()).isEqualByComparingTo("0.00");
            assertThat(cli002Paid.compensatoryInterestAllocated()).isEqualByComparingTo("1.66");
            assertThat(cli002Paid.capitalAllocated()).isEqualByComparingTo("250.00");
        }

        /**
         * Verifies CLI-006 USD credit line (TEA 18.00%, mora 4.00%) against BCRP USD caps
         * and exact single-payment interest math for REC-9106 ($ 98.00).
         */
        @Test
        void verifiesCli006UsdRateCapsAndPurchaseInterest() {
            // Arrange
            InterestRate usdComp = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.18"), null);
            InterestRate usdMora = new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.04"), null);
            BigDecimal bcrpUsdCompCap = new BigDecimal("1.0314");
            BigDecimal bcrpUsdMoraCap = new BigDecimal("0.1547");

            // Act
            engine.validateRateCaps(usdComp, usdMora, bcrpUsdCompCap, bcrpUsdMoraCap);
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    LocalDateTime.of(2026, 11, 26, 14, 20), 17, LocalTime.of(23, 59), 28);
            int scheduledDays = CommercialCalendar.daysBetween(LocalDate.of(2026, 11, 26), cycle.paymentDate());
            int elapsedDays = CommercialCalendar.daysBetween(LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 3));
            BigDecimal scheduledInterest = engine.calculateSinglePaymentInterest(
                    new BigDecimal("98.00"), usdComp, scheduledDays);
            BigDecimal accruedInterest = engine.calculateSinglePaymentInterest(
                    new BigDecimal("98.00"), usdComp, elapsedDays);
            BigDecimal totalDebt = new BigDecimal("98.00").add(scheduledInterest);
            BigDecimal available = engine.calculateAvailableCredit(new BigDecimal("400.00"), totalDebt);

            // Assert
            assertThat(scheduledDays).isEqualTo(32);
            assertThat(elapsedDays).isEqualTo(7);
            assertThat(scheduledInterest).isEqualByComparingTo("1.45");
            assertThat(accruedInterest).isEqualByComparingTo("0.32");
            assertThat(totalDebt).isEqualByComparingTo("99.45");
            assertThat(available).isEqualByComparingTo("300.55");
        }
    }

    /**
     * Error-path tests verifying Art. 1221 partial payment rejection on Prof. Senmache's reference case.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies Art. 1221 C.C. rejects partial payment below total due on Senmache's S/ 136.00 case.
         */
        @Test
        void rejectsPartialPaymentUnderArt1221() {
            // Arrange
            Corte corte = new Corte(
                    UUID.randomUUID(), LocalDateTime.of(2026, 11, 21, 23, 59), LocalDate.of(2026, 11, 26),
                    new BigDecimal("136.00"), new BigDecimal("1.29"), new BigDecimal("137.29"), CutoffStatus.VENCIDO);

            // Act
            Throwable thrown = catchThrowable(() -> allocationService.allocatePayment(
                    corte, new BigDecimal("0.27"), new BigDecimal("0.51"),
                    new BigDecimal("137.29"), PaymentMethod.EFECTIVO, null));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "PARTIAL_PAYMENT_REJECTED");
        }
    }
}
