package com.credi.credit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link FinancialEngine} covering BCRP rate cap validation,
 * single-payment daily effective compounding, French-method installment schedules
 * with total grace capitalization, moratory interest, and revolving credit availability.
 */
class FinancialEngineTest {

    private static final InterestRate TEA_18_50 =
            new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);
    private static final InterestRate TEAM_3_50 =
            new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.0350"), null);
    private static final InterestRate TEA_ZERO =
            new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, BigDecimal.ZERO, null);

    private final FinancialEngine engine = new FinancialEngine();

    /**
     * Happy-path financial calculations matching Peruvian commercial credit specifications.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies REC-8840 single-payment interest for S/ 38.50 over 24 days at 18.50% TEA.
         */
        @Test
        void calculateSinglePaymentInterestRec8840ReturnsExactInterestAndTotal() {
            // Arrange
            BigDecimal principal = new BigDecimal("38.50");
            int elapsedDays = 24;

            // Act
            BigDecimal interest = engine.calculateSinglePaymentInterest(principal, TEA_18_50, elapsedDays);
            BigDecimal total = principal.add(interest);

            // Assert
            assertThat(interest).isEqualByComparingTo("0.44");
            assertThat(total).isEqualByComparingTo("38.94");
        }

        /**
         * Verifies REC-9010 single-payment interest for S/ 250.00 over 14 days at 18.50% TEA.
         */
        @Test
        void calculateSinglePaymentInterestRec9010ReturnsExactInterestAndTotal() {
            // Arrange
            BigDecimal principal = new BigDecimal("250.00");
            int elapsedDays = 14;

            // Act
            BigDecimal interest = engine.calculateSinglePaymentInterest(principal, TEA_18_50, elapsedDays);
            BigDecimal total = principal.add(interest);

            // Assert
            assertThat(interest).isEqualByComparingTo("1.66");
            assertThat(total).isEqualByComparingTo("251.66");
        }

        /**
         * Verifies French-method installment plan Case 1 with 16-day total grace capitalization
         * for S/ 120.00 purchased on 2026-10-20 with cut-off 25/10 and payment day 5.
         */
        @Test
        void calculateInstallmentPlanFrenchGraceCase1ReturnsExactScheduleAndTotals() {
            // Arrange
            BigDecimal principal = new BigDecimal("120.00");
            LocalDateTime purchaseDateTime = LocalDateTime.of(2026, 10, 20, 10, 0);
            int diaCorte = 25;
            LocalTime horaCorte = LocalTime.of(20, 0);
            int diaPago = 5;
            int installments = 3;

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchaseDateTime, diaCorte, horaCorte, diaPago, installments);

            // Assert
            assertThat(plan.graceDays()).isEqualTo(16);
            assertThat(plan.capitalizedPrincipal()).isEqualByComparingTo("120.91");
            assertThat(plan.schedule()).hasSize(3);
            assertThat(plan.schedule().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 5));
            assertThat(plan.schedule().get(1).dueDate()).isEqualTo(LocalDate.of(2027, 1, 5));
            assertThat(plan.schedule().get(2).dueDate()).isEqualTo(LocalDate.of(2027, 2, 5));
            assertThat(plan.schedule().get(0).totalInstallment()).isEqualByComparingTo("41.46");
            assertThat(plan.schedule().get(1).totalInstallment()).isEqualByComparingTo("41.46");
            assertThat(plan.schedule().get(2).totalInstallment()).isEqualByComparingTo("41.45");
            assertThat(plan.totalPayable()).isEqualByComparingTo("124.37");
            assertThat(plan.totalInterest()).isEqualByComparingTo("4.37");
            assertThat(plan.schedule().get(2).remainingBalance()).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies French-method installment plan Case 2 due dates and 11-day grace period
         * for a purchase on 2026-09-15 with cut-off 20/09 and payment day 26.
         */
        @Test
        void calculateInstallmentPlanFrenchGraceCase2ResolvesDueDatesAndZeroBalance() {
            // Arrange
            BigDecimal principal = new BigDecimal("120.00");
            LocalDateTime purchaseDateTime = LocalDateTime.of(2026, 9, 15, 10, 0);
            int diaCorte = 20;
            LocalTime horaCorte = LocalTime.of(20, 0);
            int diaPago = 26;
            int installments = 3;

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchaseDateTime, diaCorte, horaCorte, diaPago, installments);

            // Assert
            assertThat(plan.graceDays()).isEqualTo(11);
            assertThat(plan.schedule()).hasSize(3);
            assertThat(plan.schedule().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 10, 26));
            assertThat(plan.schedule().get(1).dueDate()).isEqualTo(LocalDate.of(2026, 11, 26));
            assertThat(plan.schedule().get(2).dueDate()).isEqualTo(LocalDate.of(2026, 12, 26));
            assertThat(plan.schedule().get(2).remainingBalance()).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies that S/ 100.00 split into 3 installments at 0% interest closes at 0.00.
         */
        @Test
        void calculateInstallmentPlanZeroRateHundredOverThreeClosesAtZeroBalance() {
            // Arrange
            BigDecimal principal = new BigDecimal("100.00");
            LocalDateTime purchaseDateTime = LocalDateTime.of(2026, 10, 1, 10, 0);

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    principal, TEA_ZERO, purchaseDateTime, 20, LocalTime.of(20, 0), 26, 3);

            // Assert
            assertThat(plan.totalInterest()).isEqualByComparingTo("0.00");
            assertThat(plan.totalPayable()).isEqualByComparingTo("100.00");
            assertThat(plan.schedule().get(0).totalInstallment()).isEqualByComparingTo("33.33");
            assertThat(plan.schedule().get(1).totalInstallment()).isEqualByComparingTo("33.33");
            assertThat(plan.schedule().get(2).totalInstallment()).isEqualByComparingTo("33.34");
            assertThat(plan.schedule().get(2).remainingBalance()).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies CLI-001 moratory accrual for S/ 142.78 over 5 days late at 3.50% TEAM equals 0.07.
         */
        @Test
        void calculateMoratoryInterestCli001FiveDaysLateReturnsExactMora() {
            // Arrange
            BigDecimal cutoffTotal = new BigDecimal("142.78");
            LocalDate dueDate = LocalDate.of(2026, 11, 5);
            LocalDate paymentDate = LocalDate.of(2026, 11, 10);

            // Act
            BigDecimal mora = engine.calculateMoratoryInterest(cutoffTotal, TEAM_3_50, dueDate, paymentDate);
            BigDecimal totalDue = cutoffTotal.add(mora);

            // Assert
            assertThat(mora).isEqualByComparingTo("0.07");
            assertThat(totalDue).isEqualByComparingTo("142.85");
        }

        /**
         * Verifies single-installment French schedule and total debt aggregation helpers.
         */
        @Test
        void calculateSingleInstallmentAndDebtAggregationWorkAsExpected() {
            // Arrange
            BigDecimal principal = new BigDecimal("100.00");
            LocalDateTime purchase = LocalDateTime.of(2026, 10, 10, 10, 0);

            // Act
            InstallmentPlan singlePlan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchase, 25, LocalTime.of(23, 59), 5, 1);
            BigDecimal totalDebt = engine.calculateTotalDebt(
                    new BigDecimal("142.85"), new BigDecimal("207.67"), new BigDecimal("74.31"));

            // Assert
            assertThat(singlePlan.schedule()).hasSize(1);
            assertThat(singlePlan.schedule().get(0).remainingBalance()).isEqualByComparingTo("0.00");
            assertThat(totalDebt).isEqualByComparingTo("424.83");
        }

        /**
         * Verifies zero-grace month-end anchoring from Jan 31 does not drift after February (M-09).
         */
        @Test
        void calculateInstallmentPlanZeroGraceMonthEndPreservesThirtyFirstAfterFebruary() {
            // Arrange
            BigDecimal principal = new BigDecimal("180.00");
            LocalDateTime jan31Purchase = LocalDateTime.of(2027, 1, 31, 10, 0);

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, jan31Purchase, 25, LocalTime.of(23, 59), 5, 6, false);

            // Assert
            assertThat(plan.schedule()).extracting(InstallmentScheduleRow::dueDate)
                    .containsExactly(
                            LocalDate.of(2027, 2, 28),
                            LocalDate.of(2027, 3, 31),
                            LocalDate.of(2027, 4, 30),
                            LocalDate.of(2027, 5, 31),
                            LocalDate.of(2027, 6, 30),
                            LocalDate.of(2027, 7, 31));
        }

        /**
         * Verifies fractional weight quantities (0.500 * 9.50 and 1.250 * 4.80),
         * multi-horizon French schedules n in {1, 2, 3, 6, 12} with exact P' amortization sums,
         * and zero-rate handling across all formulas.
         */
        @Test
        void verifyFractionalWeightTotalsMultiHorizonFrenchSchedulesAndZeroRateFormulas() {
            // Arrange
            BigDecimal weightedHalfKg = new BigDecimal("0.500").multiply(new BigDecimal("9.50"));
            BigDecimal weightedOneQuarterKg = new BigDecimal("1.250").multiply(new BigDecimal("4.80"));
            BigDecimal weightedTotal = weightedHalfKg.add(weightedOneQuarterKg);
            LocalDateTime purchaseDate = LocalDateTime.of(2026, 10, 20, 10, 0);
            int[] horizons = {1, 2, 3, 6, 12};

            // Act
            BigDecimal weightedSingleInterest = engine.calculateSinglePaymentInterest(
                    weightedTotal, TEA_18_50, 16);
            BigDecimal zeroSingleInterest = engine.calculateSinglePaymentInterest(weightedTotal, TEA_ZERO, 24);
            BigDecimal zeroMora = engine.calculateMoratoryInterest(
                    new BigDecimal("142.78"), TEA_ZERO, LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 10));

            // Assert
            assertThat(weightedHalfKg).isEqualByComparingTo("4.75");
            assertThat(weightedOneQuarterKg).isEqualByComparingTo("6.00");
            assertThat(weightedTotal).isEqualByComparingTo("10.75");
            assertThat(weightedSingleInterest).isEqualByComparingTo("0.08");
            assertThat(zeroSingleInterest).isEqualByComparingTo("0.00");
            assertThat(zeroMora).isEqualByComparingTo("0.00");

            for (int n : horizons) {
                InstallmentPlan plan = engine.calculateInstallmentPlan(
                        new BigDecimal("240.00"), TEA_18_50, purchaseDate, 25, LocalTime.of(23, 59), 5, n);
                BigDecimal sumAmortizations = plan.schedule().stream()
                        .map(InstallmentScheduleRow::principal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                assertThat(plan.schedule()).hasSize(n);
                assertThat(plan.schedule().get(n - 1).remainingBalance()).isEqualByComparingTo("0.00");
                assertThat(sumAmortizations).isEqualByComparingTo(plan.capitalizedPrincipal());

                InstallmentPlan zeroPlan = engine.calculateInstallmentPlan(
                        new BigDecimal("240.00"), TEA_ZERO, purchaseDate, 25, LocalTime.of(23, 59), 5, n);
                BigDecimal zeroAmortizations = zeroPlan.schedule().stream()
                        .map(InstallmentScheduleRow::principal)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                assertThat(zeroPlan.totalInterest()).isEqualByComparingTo("0.00");
                assertThat(zeroPlan.schedule().get(n - 1).remainingBalance()).isEqualByComparingTo("0.00");
                assertThat(zeroAmortizations).isEqualByComparingTo("240.00");
            }
        }

        /**
         * Verifies zero-grace mode (applyGracePeriod = false) for S/ 120.00 in 3 installments at 18.50% TEA
         * yields 0 grace days, installments 41.15 / 41.15 / 41.14, total S/ 123.44, and 0.00 ending balance.
         */
        @Test
        void calculateInstallmentPlanZeroGraceModeReturnsExactScheduleAndTotals() {
            // Arrange
            BigDecimal principal = new BigDecimal("120.00");
            LocalDateTime purchaseDateTime = LocalDateTime.of(2026, 10, 20, 10, 0);

            // Act
            InstallmentPlan zeroGracePlan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchaseDateTime, 25, LocalTime.of(20, 0), 5, 3, false);
            InstallmentPlan explicitGracePlan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchaseDateTime, 25, LocalTime.of(20, 0), 5, 3, true);

            // Assert
            assertThat(zeroGracePlan.graceDays()).isZero();
            assertThat(zeroGracePlan.graceInterest()).isEqualByComparingTo("0.00");
            assertThat(zeroGracePlan.capitalizedPrincipal()).isEqualByComparingTo("120.00");
            assertThat(zeroGracePlan.firstInstallmentDueDate()).isEqualTo(LocalDate.of(2026, 11, 20));
            assertThat(zeroGracePlan.schedule()).hasSize(3);
            assertThat(zeroGracePlan.schedule().get(0).totalInstallment()).isEqualByComparingTo("41.15");
            assertThat(zeroGracePlan.schedule().get(1).totalInstallment()).isEqualByComparingTo("41.15");
            assertThat(zeroGracePlan.schedule().get(2).totalInstallment()).isEqualByComparingTo("41.14");
            assertThat(zeroGracePlan.totalPayable()).isEqualByComparingTo("123.44");
            assertThat(zeroGracePlan.totalInterest()).isEqualByComparingTo("3.44");
            assertThat(zeroGracePlan.schedule().get(2).remainingBalance()).isEqualByComparingTo("0.00");
            assertThat(explicitGracePlan.graceDays()).isEqualTo(16);
            assertThat(explicitGracePlan.totalPayable()).isEqualByComparingTo("124.37");
        }

        /**
         * Verifies recording cases G1 (150 TNA 36% diaria 26d -> 3.95 comp, 0.24 mora, 154.19),
         * G2 (55.10 cuota 32d -> 1.30 overdue comp, 3.66 total comp), and G3 (136.00 18d -> 1.80 comp).
         */
        @Test
        void verifyRecordingCasesG1G2G3AndSinglePurchaseOverdueCompensatory() {
            // Arrange
            InterestRate tna36Daily = new InterestRate(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.3600"), 1);
            InterestRate tea12 = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1200"), null);
            InterestRate tea30 = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.3000"), null);

            // Act
            BigDecimal g1Comp = engine.calculateSinglePaymentInterest(
                    new BigDecimal("150.00"), tna36Daily, 26);
            BigDecimal g1Mora = engine.calculateMoratoryInterest(
                    new BigDecimal("150.00").add(g1Comp),
                    tea12,
                    LocalDate.of(2026, 11, 5),
                    LocalDate.of(2026, 11, 10));
            BigDecimal g1Total = new BigDecimal("150.00").add(g1Comp).add(g1Mora);

            BigDecimal g2OverdueComp = engine.calculateOverdueCompensatoryInterest(
                    new BigDecimal("55.10"),
                    tea30,
                    LocalDate.of(2026, 10, 9),
                    LocalDate.of(2026, 11, 10));
            BigDecimal g2TotalComp = new BigDecimal("2.36").add(g2OverdueComp);

            BigDecimal g3Comp = engine.calculateSinglePaymentInterest(
                    new BigDecimal("136.00"), tea30, 18);

            BigDecimal jorgeOverdue = engine.calculateSinglePurchaseOverdueCompensatory(
                    new BigDecimal("300.00"),
                    new BigDecimal("2.27"),
                    TEA_18_50,
                    LocalDate.of(2026, 8, 20),
                    LocalDate.of(2026, 9, 5),
                    LocalDate.of(2026, 11, 10));

            // Assert
            assertThat(g1Comp).isEqualByComparingTo("3.95");
            assertThat(g1Mora).isEqualByComparingTo("0.24");
            assertThat(g1Total).isEqualByComparingTo("154.19");
            assertThat(g2OverdueComp).isEqualByComparingTo("1.30");
            assertThat(g2TotalComp).isEqualByComparingTo("3.66");
            assertThat(g3Comp).isEqualByComparingTo("1.80");
            assertThat(jorgeOverdue).isEqualByComparingTo("9.56");
        }
    }

    /**
     * Error and business-rule violation tests for invalid inputs and BCRP cap breaches.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that exceeding the BCRP compensatory TEA cap throws {@link BusinessRuleViolationException}.
         */
        @Test
        void validateRateCapsCompensatoryExceedsCapThrowsBusinessRuleViolation() {
            // Arrange
            InterestRate highComp =
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("1.2000"), null);
            InterestRate mora =
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1000"), null);
            BigDecimal maxComp = new BigDecimal("1.1000");
            BigDecimal maxMora = new BigDecimal("0.1500");

            // Act
            Throwable thrown = catchThrowable(() -> engine.validateRateCaps(highComp, mora, maxComp, maxMora));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("Compensatory TEA");
        }

        /**
         * Verifies that exceeding the BCRP moratory TEA cap throws {@link BusinessRuleViolationException}.
         */
        @Test
        void validateRateCapsMoratoryExceedsCapThrowsBusinessRuleViolation() {
            // Arrange
            InterestRate comp =
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.5000"), null);
            InterestRate highMora =
                    new InterestRate(RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.2500"), null);
            BigDecimal maxComp = new BigDecimal("1.1000");
            BigDecimal maxMora = new BigDecimal("0.1500");

            // Act
            Throwable thrown = catchThrowable(() -> engine.validateRateCaps(comp, highMora, maxComp, maxMora));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("Moratory TEA");
        }

        /**
         * Verifies that non-positive principals and negative days are rejected.
         */
        @Test
        void calculateSinglePaymentAndInstallmentRejectInvalidArguments() {
            // Arrange
            BigDecimal zero = BigDecimal.ZERO;
            LocalDateTime now = LocalDateTime.of(2026, 10, 10, 10, 0);

            // Act
            Throwable zeroPrincipalThrown = catchThrowable(
                    () -> engine.calculateSinglePaymentInterest(zero, TEA_18_50, 10));
            Throwable negDaysThrown = catchThrowable(
                    () -> engine.calculateSinglePaymentInterest(BigDecimal.TEN, TEA_18_50, -1));
            Throwable zeroInstallmentsThrown = catchThrowable(
                    () -> engine.calculateInstallmentPlan(
                            BigDecimal.TEN, TEA_18_50, now, 20, LocalTime.of(20, 0), 26, 0));
            Throwable zeroPlanPrincipalThrown = catchThrowable(
                    () -> engine.calculateInstallmentPlan(
                            zero, TEA_18_50, now, 20, LocalTime.of(20, 0), 26, 2));

            // Assert
            assertThat(zeroPrincipalThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(negDaysThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(zeroInstallmentsThrown).isInstanceOf(IllegalArgumentException.class);
            assertThat(zeroPlanPrincipalThrown).isInstanceOf(IllegalArgumentException.class);
        }

        /**
         * Verifies that requesting invalid installment horizons or exceeding credit availability throws.
         */
        @Test
        void validateInstallmentHorizonAndCreditAvailabilityRejectViolations() {
            // Arrange
            int requested = 13;
            int maxAllowed = 12;
            LocalDate dueDate = LocalDate.of(2026, 11, 5);

            // Act
            Throwable maxHorizonThrown = catchThrowable(
                    () -> engine.validateInstallmentHorizon(requested, maxAllowed));
            Throwable zeroHorizonThrown = catchThrowable(
                    () -> engine.validateInstallmentHorizon(0, maxAllowed));
            Throwable creditThrown = catchThrowable(
                    () -> engine.validateCreditAvailability(
                            new BigDecimal("500.00"), new BigDecimal("424.83"), new BigDecimal("100.00")));
            Throwable negativeMoraCutoffThrown = catchThrowable(
                    () -> engine.calculateMoratoryInterest(
                            new BigDecimal("-1.00"), TEAM_3_50, dueDate, dueDate.plusDays(1)));

            // Assert
            assertThat(maxHorizonThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(zeroHorizonThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(creditThrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("exceeds available credit");
            assertThat(negativeMoraCutoffThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Boundary and neutral-case tests for d_g = 0, cycle rollover, exact caps, and on-time mora.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies explicitly that d_g = 0 produces zero effective rate and 0.00 single-payment interest.
         */
        @Test
        void zeroGraceDaysReturnsZeroEffectiveRateAndZeroInterestWithoutError() {
            // Arrange
            BigDecimal principal = new BigDecimal("120.00");
            int zeroGraceDays = 0;

            // Act
            BigDecimal effectiveRate = TEA_18_50.toEffectiveForDays(zeroGraceDays);
            BigDecimal interest = engine.calculateSinglePaymentInterest(principal, TEA_18_50, zeroGraceDays);

            // Assert
            assertThat(effectiveRate).isEqualByComparingTo("0.0000000");
            assertThat(interest).isEqualByComparingTo("0.00");
        }

        /**
         * Documents CommercialCalendar.resolveCycleForPurchase invariant when diaPago equals diaCorte:
         * payment date shifts to the next month, yielding 31 grace days for 26 -> 26 next month.
         */
        @Test
        void calculateInstallmentPlanDiaPagoEqualsDiaCorteResolvesNextMonthWith31GraceDays() {
            // Arrange
            BigDecimal principal = new BigDecimal("120.00");
            LocalDateTime purchaseDateTime = LocalDateTime.of(2026, 10, 26, 10, 0);
            int diaCorte = 26;
            LocalTime horaCorte = LocalTime.of(20, 0);
            int diaPago = 26;

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    principal, TEA_18_50, purchaseDateTime, diaCorte, horaCorte, diaPago, 2);

            // Assert
            assertThat(plan.cyclePaymentDate()).isEqualTo(LocalDate.of(2026, 11, 26));
            assertThat(plan.graceDays()).isEqualTo(31);
            assertThat(plan.graceInterest()).isEqualByComparingTo("1.77");
            assertThat(plan.capitalizedPrincipal()).isEqualByComparingTo("121.77");
        }

        /**
         * Verifies moratory interest is 0.00 on exact due date and accrues starting 1 day late.
         */
        @Test
        void calculateMoratoryInterestBoundaryBetweenDueDateAndOneDayLate() {
            // Arrange
            BigDecimal cutoffTotal = new BigDecimal("250.00");
            LocalDate dueDate = LocalDate.of(2026, 10, 26);

            // Act
            BigDecimal moraOnDueDate = engine.calculateMoratoryInterest(
                    cutoffTotal, TEA_18_50, dueDate, dueDate);
            BigDecimal moraOneDayLate = engine.calculateMoratoryInterest(
                    cutoffTotal, TEA_18_50, dueDate, dueDate.plusDays(1));
            BigDecimal moraZeroCutoff = engine.calculateMoratoryInterest(
                    BigDecimal.ZERO, TEA_18_50, dueDate, dueDate.plusDays(5));

            // Assert
            assertThat(moraOnDueDate).isEqualByComparingTo("0.00");
            assertThat(moraOneDayLate).isEqualByComparingTo("0.12");
            assertThat(moraZeroCutoff).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies rates exactly equal to BCRP caps and null caps pass without violation,
         * and available credit floors at 0.00 when debt exceeds limit.
         */
        @Test
        void validateRateCapsExactEqualityAndAvailableCreditBoundaries() {
            // Arrange
            BigDecimal exactCompCap = new BigDecimal("0.1850000000");
            BigDecimal exactMoraCap = new BigDecimal("0.0350000000");
            BigDecimal limit = new BigDecimal("500.00");
            BigDecimal excessDebt = new BigDecimal("650.00");

            // Act
            Throwable exactCapsThrown = catchThrowable(
                    () -> engine.validateRateCaps(TEA_18_50, TEAM_3_50, exactCompCap, exactMoraCap));
            Throwable nullCapsThrown = catchThrowable(
                    () -> engine.validateRateCaps(TEA_18_50, TEAM_3_50, null, null));
            Throwable exactCreditThrown = catchThrowable(
                    () -> engine.validateCreditAvailability(limit, new BigDecimal("350.00"), new BigDecimal("150.00")));
            BigDecimal flooredAvailable = engine.calculateAvailableCredit(limit, excessDebt);
            BigDecimal nullDebtTotal = engine.calculateTotalDebt(null, null, null);

            // Assert
            assertThat(exactCapsThrown).isNull();
            assertThat(nullCapsThrown).isNull();
            assertThat(exactCreditThrown).isNull();
            assertThat(flooredAvailable).isEqualByComparingTo("0.00");
            assertThat(nullDebtTotal).isEqualByComparingTo("0.00");
        }

        /**
         * Verifies tiny principal rounding closes remaining balance early at 0.00 without negative balance.
         */
        @Test
        void tinyPrincipalEarlyPayoffRoundingClosesAtZeroWithoutNegativeBalance() {
            // Arrange
            BigDecimal tinyPrincipal = new BigDecimal("0.03");
            InterestRate highTea = new InterestRate(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.5000"), null);
            LocalDateTime purchaseDate = LocalDateTime.of(2026, 10, 20, 10, 0);

            // Act
            InstallmentPlan plan = engine.calculateInstallmentPlan(
                    tinyPrincipal, highTea, purchaseDate, 25, LocalTime.of(23, 59), 5, 3);

            // Assert
            assertThat(plan.schedule()).hasSize(3);
            assertThat(plan.schedule().get(2).remainingBalance()).isEqualByComparingTo("0.00");
        }
    }

    @Nested
    class CashFlowTcea {

        private InstallmentScheduleRow row(int n, LocalDate due, String amount) {
            return new InstallmentScheduleRow(
                    n, due, new BigDecimal(amount), BigDecimal.ZERO, new BigDecimal(amount), BigDecimal.ZERO);
        }

        @Test
        void rec9107ResolvesDatedCashFlowIrrOnBase360() {
            // Arrange: S/ 180.00 on 2026-11-10, three installments of 63.49 (56, 87, 115 days)
            List<InstallmentScheduleRow> rows = List.of(
                    row(1, LocalDate.of(2027, 1, 5), "63.49"),
                    row(2, LocalDate.of(2027, 2, 5), "63.49"),
                    row(3, LocalDate.of(2027, 3, 5), "63.49"));

            // Act
            BigDecimal tcea = engine.calculateCashFlowTcea(new BigDecimal("180.00"), LocalDate.of(2026, 11, 10), rows);

            // Assert
            assertThat(tcea.setScale(7, RoundingMode.HALF_UP)).isEqualByComparingTo("0.2676919");
        }

        @Test
        void returnsZeroWhenThereIsNoFinancialCost() {
            List<InstallmentScheduleRow> rows = List.of(
                    row(1, LocalDate.of(2026, 12, 5), "60.00"),
                    row(2, LocalDate.of(2027, 1, 5), "60.00"),
                    row(3, LocalDate.of(2027, 2, 5), "60.00"));

            BigDecimal tcea = engine.calculateCashFlowTcea(new BigDecimal("180.00"), LocalDate.of(2026, 11, 10), rows);

            assertThat(tcea).isEqualByComparingTo("0.0000000000");
        }
    }
}
