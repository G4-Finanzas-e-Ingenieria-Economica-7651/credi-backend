package com.credi.credit.domain.service;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.domain.valueobject.InterestRate;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Pure domain financial engine executing Peruvian commercial credit mathematics.
 *
 * <p>Implements BCRP Circular 0008-2021-BCRP annual effective rate cap validation,
 * single-payment daily effective compounding, French-method installment schedules with
 * total grace capitalization and exact closing-balance adjustment ({@code 0.00}),
 * overdue moratory accrual, and revolving credit availability math.</p>
 */
@Service
public class FinancialEngine {

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /**
     * Constructs a stateless financial calculation engine.
     */
    public FinancialEngine() {
    }

    /**
     * Validates that contracted compensatory and moratory rates do not exceed active BCRP TEA ceilings.
     *
     * @param compensatoryRate agreed compensatory rate specification
     * @param moratoryRate agreed moratory rate specification
     * @param maxCompensatoryTea active BCRP maximum compensatory annual effective rate
     * @param maxMoratoryTea active BCRP maximum moratory annual effective rate
     * @throws BusinessRuleViolationException if either rate exceeds the BCRP statutory cap
     */
    public void validateRateCaps(
            InterestRate compensatoryRate,
            InterestRate moratoryRate,
            BigDecimal maxCompensatoryTea,
            BigDecimal maxMoratoryTea) {
        Objects.requireNonNull(compensatoryRate, "Compensatory rate must not be null.");
        Objects.requireNonNull(moratoryRate, "Moratory rate must not be null.");

        if (maxCompensatoryTea != null) {
            BigDecimal compTea = compensatoryRate.toAnnualEffectiveRounded10();
            if (compTea.compareTo(maxCompensatoryTea) > 0) {
                throw new BusinessRuleViolationException(
                        "BCRP_COMPENSATORY_CAP_EXCEEDED",
                        "Compensatory TEA " + compTea + " exceeds active BCRP cap " + maxCompensatoryTea + ".");
            }
        }
        if (maxMoratoryTea != null) {
            BigDecimal moraTea = moratoryRate.toAnnualEffectiveRounded10();
            if (moraTea.compareTo(maxMoratoryTea) > 0) {
                throw new BusinessRuleViolationException(
                        "BCRP_MORATORY_CAP_EXCEEDED",
                        "Moratory TEA " + moraTea + " exceeds active BCRP cap " + maxMoratoryTea + ".");
            }
        }
    }

    /**
     * Validates that the requested number of installments fits within the client's contracted term.
     *
     * @param requestedInstallments requested number of monthly installments
     * @param maxAllowedMonths contracted maximum term in months
     * @throws BusinessRuleViolationException if {@code requestedInstallments} is outside {@code 1..maxAllowedMonths}
     */
    public void validateInstallmentHorizon(int requestedInstallments, int maxAllowedMonths) {
        if (requestedInstallments <= 0 || requestedInstallments > maxAllowedMonths) {
            throw new BusinessRuleViolationException(
                    "MAX_INSTALLMENTS_EXCEEDED",
                    "Requested installments (" + requestedInstallments
                            + ") must be between 1 and " + maxAllowedMonths + ".");
        }
    }

    /**
     * Computes compensatory interest for a single end-of-cycle payment purchase.
     *
     * <p>Applies daily effective compounding {@code C * [(1 + TED)^d - 1]} over
     * {@code elapsedDays} exact calendar days on a 360-day year basis.</p>
     *
     * @param principal credit purchase principal
     * @param compensatoryRate agreed compensatory rate
     * @param elapsedDays days elapsed from purchase date to cycle payment date
     * @return compensatory interest rounded to two decimal places ({@code HALF_UP})
     * @throws IllegalArgumentException if {@code principal <= 0} or {@code elapsedDays < 0}
     */
    public BigDecimal calculateSinglePaymentInterest(
            BigDecimal principal,
            InterestRate compensatoryRate,
            int elapsedDays) {
        Objects.requireNonNull(principal, "Principal must not be null.");
        Objects.requireNonNull(compensatoryRate, "Compensatory rate must not be null.");
        if (principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Principal must be greater than zero.");
        }
        if (elapsedDays < 0) {
            throw new IllegalArgumentException("Elapsed days must not be negative.");
        }
        BigDecimal factor = compensatoryRate.toEffectiveForDays(elapsedDays);
        return principal.multiply(factor, MC).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Computes a complete French-method installment plan with total grace capitalization.
     *
     * <p>Capitalizes the initial principal across exact calendar days from purchase date
     * to the resolved cycle payment date ({@code P' = P * (1 + TED)^d_gracia}), computes the
     * constant 30-day periodic installment {@code R}, and adjusts the final installment so
     * the ending balance closes exactly at {@code 0.00}.</p>
     *
     * @param principal original credit purchase principal
     * @param compensatoryRate agreed compensatory rate
     * @param purchaseDateTime purchase registration timestamp
     * @param diaCorte contracted monthly cut-off day (1..28)
     * @param horaCorte contracted cut-off time of day
     * @param diaPago contracted monthly payment day (1..28)
     * @param installments requested installment count (1 or more)
     * @return complete {@link InstallmentPlan} with schedule rows
     * @throws IllegalArgumentException if {@code principal <= 0} or {@code installments < 1}
     */
    public InstallmentPlan calculateInstallmentPlan(
            BigDecimal principal,
            InterestRate compensatoryRate,
            LocalDateTime purchaseDateTime,
            int diaCorte,
            LocalTime horaCorte,
            int diaPago,
            int installments) {
        return calculateInstallmentPlan(
                principal,
                compensatoryRate,
                purchaseDateTime,
                diaCorte,
                horaCorte,
                diaPago,
                installments,
                true);
    }

    /**
     * Computes a complete French-method installment plan with optional total grace capitalization.
     *
     * <p>When {@code applyGracePeriod} is {@code true}, capitalizes the initial principal across exact
     * calendar days from purchase date to the resolved cycle payment date
     * ({@code P' = P * (1 + TED)^d_gracia}) and anchors installment 1 one month after the cycle payment date.
     * When {@code applyGracePeriod} is {@code false}, skips grace capitalization ({@code graceDays = 0},
     * {@code P' = P}) and anchors installment 1 one month after the purchase date.</p>
     *
     * @param principal original credit purchase principal
     * @param compensatoryRate agreed compensatory rate
     * @param purchaseDateTime purchase registration timestamp
     * @param diaCorte contracted monthly cut-off day (1..28)
     * @param horaCorte contracted cut-off time of day
     * @param diaPago contracted monthly payment day (1..28)
     * @param installments requested installment count (1 or more)
     * @param applyGracePeriod whether to capitalize total grace days before the first installment
     * @return complete {@link InstallmentPlan} with schedule rows
     * @throws IllegalArgumentException if {@code principal <= 0} or {@code installments < 1}
     */
    public InstallmentPlan calculateInstallmentPlan(
            BigDecimal principal,
            InterestRate compensatoryRate,
            LocalDateTime purchaseDateTime,
            int diaCorte,
            LocalTime horaCorte,
            int diaPago,
            int installments,
            boolean applyGracePeriod) {
        Objects.requireNonNull(principal, "Principal must not be null.");
        Objects.requireNonNull(compensatoryRate, "Compensatory rate must not be null.");
        if (principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Principal must be greater than zero.");
        }
        if (installments <= 0) {
            throw new IllegalArgumentException("Installments must be at least 1.");
        }

        BigDecimal initialPrincipal = principal.setScale(2, RoundingMode.HALF_UP);
        CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                purchaseDateTime, diaCorte, horaCorte, diaPago);
        LocalDate cyclePaymentDate = cycle.paymentDate();

        int graceDays;
        BigDecimal capitalizedPrincipal;
        BigDecimal graceInterest;
        LocalDate anchorDate;

        if (applyGracePeriod) {
            graceDays = CommercialCalendar.daysBetween(purchaseDateTime.toLocalDate(), cyclePaymentDate);
            BigDecimal graceFactor = BigDecimal.ONE.add(compensatoryRate.toEffectiveForDays(graceDays), MC);
            capitalizedPrincipal = initialPrincipal.multiply(graceFactor, MC)
                    .setScale(2, RoundingMode.HALF_UP);
            graceInterest = capitalizedPrincipal.subtract(initialPrincipal).setScale(2, RoundingMode.HALF_UP);
            anchorDate = cyclePaymentDate;
        } else {
            graceDays = 0;
            graceInterest = ZERO_MONEY;
            capitalizedPrincipal = initialPrincipal;
            anchorDate = purchaseDateTime.toLocalDate();
        }
        LocalDate firstDueDate = anchorDate.plusMonths(1);

        BigDecimal tem = compensatoryRate.toMonthlyEffective();
        BigDecimal temPersisted = tem.setScale(10, RoundingMode.HALF_UP);

        BigDecimal constantInstallment = computeConstantInstallment(capitalizedPrincipal, tem, installments);
        List<InstallmentScheduleRow> rows = buildScheduleRows(
                capitalizedPrincipal, tem, constantInstallment, anchorDate, installments);

        BigDecimal scheduleInterest = rows.stream()
                .map(InstallmentScheduleRow::interest)
                .reduce(ZERO_MONEY, BigDecimal::add);
        BigDecimal totalPayable = rows.stream()
                .map(InstallmentScheduleRow::totalInstallment)
                .reduce(ZERO_MONEY, BigDecimal::add);
        BigDecimal totalInterest = graceInterest.add(scheduleInterest).setScale(2, RoundingMode.HALF_UP);

        return new InstallmentPlan(
                initialPrincipal,
                graceDays,
                graceInterest,
                capitalizedPrincipal,
                temPersisted,
                cycle.cutOffDateTime(),
                cyclePaymentDate,
                firstDueDate,
                installments,
                constantInstallment,
                totalInterest,
                totalPayable,
                rows);
    }

    /**
     * Computes the TCEA as the internal rate of return of the dated cash flows of a schedule:
     * {@code P = sum(R_k / (1 + TCEA)^(d_k / 360))}, where {@code d_k} are the real calendar days
     * from the purchase date to each due date. Credi charges no fees or insurance, so the TCEA
     * only reflects compensatory interest (including the grace period).
     *
     * @param initialPrincipal amount financed at the purchase date
     * @param originDate purchase date
     * @param rows installment schedule
     * @return annual TCEA as a decimal fraction with 10 decimals; {@code 0} when there is no financial cost
     */
    public BigDecimal calculateCashFlowTcea(
            BigDecimal initialPrincipal,
            LocalDate originDate,
            List<InstallmentScheduleRow> rows) {
        Objects.requireNonNull(originDate, "Origin date must not be null.");
        BigDecimal zero = BigDecimal.ZERO.setScale(10, RoundingMode.HALF_UP);
        if (initialPrincipal == null || initialPrincipal.signum() <= 0 || rows == null || rows.isEmpty()) {
            return zero;
        }
        List<double[]> flows = new ArrayList<>(rows.size());
        double totalFlows = 0.0;
        for (InstallmentScheduleRow row : rows) {
            if (row.totalInstallment() == null || row.totalInstallment().signum() <= 0) {
                continue;
            }
            int days = Math.max(1, CommercialCalendar.daysBetween(originDate, row.dueDate()));
            double amount = row.totalInstallment().doubleValue();
            flows.add(new double[] {amount, days / 360.0});
            totalFlows += amount;
        }
        double principal = initialPrincipal.doubleValue();
        if (flows.isEmpty() || totalFlows <= principal) {
            return zero;
        }

        double low = 0.0;
        double high = 1.0;
        while (presentValueGap(flows, principal, high) > 0.0) {
            if (high >= 1.0e6) {
                // Not bracketed below 100,000,000 % (degenerate tiny amounts); report the cap.
                return BigDecimal.valueOf(high).setScale(10, RoundingMode.HALF_UP);
            }
            low = high;
            high *= 2.0;
        }
        double rate = (low + high) / 2.0;
        for (int i = 0; i < 100; i++) {
            double gap = presentValueGap(flows, principal, rate);
            if (Math.abs(gap) < 1.0e-13) {
                break;
            }
            if (gap > 0.0) {
                low = rate;
            } else {
                high = rate;
            }
            double derivative = 0.0;
            for (double[] flow : flows) {
                derivative -= flow[0] * flow[1] * Math.pow(1.0 + rate, -flow[1] - 1.0);
            }
            double candidate = derivative == 0.0 ? Double.NaN : rate - gap / derivative;
            rate = Double.isFinite(candidate) && candidate > low && candidate < high
                    ? candidate
                    : (low + high) / 2.0;
            if (high - low < 1.0e-15) {
                break;
            }
        }
        return BigDecimal.valueOf(rate).setScale(10, RoundingMode.HALF_UP);
    }

    private static double presentValueGap(List<double[]> flows, double principal, double rate) {
        double presentValue = 0.0;
        for (double[] flow : flows) {
            presentValue += flow[0] / Math.pow(1.0 + rate, flow[1]);
        }
        return presentValue - principal;
    }

    /**
     * Computes overdue moratory interest accrued on an unpaid cut-off total after its due date.
     *
     * <p>Returns {@code 0.00} when settled on or before {@code dueDate}; otherwise compounds
     * {@code overdueCutoffTotal * [(1 + TED_mora)^d_atraso - 1]}.</p>
     *
     * @param overdueCutoffTotal original cut-off total ({@code total_corte})
     * @param moratoryRate agreed moratory rate
     * @param dueDate scheduled cut-off payment date
     * @param paymentDate effective collection or evaluation date
     * @return moratory interest rounded to two decimal places ({@code HALF_UP})
     * @throws IllegalArgumentException if {@code overdueCutoffTotal} is negative
     */
    public BigDecimal calculateMoratoryInterest(
            BigDecimal overdueCutoffTotal,
            InterestRate moratoryRate,
            LocalDate dueDate,
            LocalDate paymentDate) {
        Objects.requireNonNull(overdueCutoffTotal, "Overdue cut-off total must not be null.");
        Objects.requireNonNull(moratoryRate, "Moratory rate must not be null.");
        Objects.requireNonNull(dueDate, "Due date must not be null.");
        Objects.requireNonNull(paymentDate, "Payment date must not be null.");
        if (overdueCutoffTotal.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Overdue cut-off total must not be negative.");
        }
        if (!paymentDate.isAfter(dueDate) || overdueCutoffTotal.compareTo(BigDecimal.ZERO) == 0) {
            return ZERO_MONEY;
        }
        int daysLate = CommercialCalendar.daysBetween(dueDate, paymentDate);
        BigDecimal moraFactor = moratoryRate.toEffectiveForDays(daysLate);
        return overdueCutoffTotal.multiply(moraFactor, MC).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Computes additional compensatory interest accrued on an overdue obligation after its due date.
     *
     * <p>Returns {@code 0.00} when settled on or before {@code dueDate}; otherwise compounds
     * {@code overdueBase * [(1 + TED_comp)^d_atraso - 1]}.</p>
     *
     * @param overdueBase overdue collectible base amount
     * @param compRate agreed compensatory rate
     * @param dueDate scheduled payment due date
     * @param paymentDate effective collection or evaluation date
     * @return overdue compensatory interest rounded to two decimal places ({@code HALF_UP})
     * @throws IllegalArgumentException if {@code overdueBase} is negative
     */
    public BigDecimal calculateOverdueCompensatoryInterest(
            BigDecimal overdueBase,
            InterestRate compRate,
            LocalDate dueDate,
            LocalDate paymentDate) {
        Objects.requireNonNull(overdueBase, "Overdue base must not be null.");
        Objects.requireNonNull(compRate, "Compensatory rate must not be null.");
        Objects.requireNonNull(dueDate, "Due date must not be null.");
        Objects.requireNonNull(paymentDate, "Payment date must not be null.");
        if (overdueBase.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Overdue base must not be negative.");
        }
        if (!paymentDate.isAfter(dueDate) || overdueBase.compareTo(BigDecimal.ZERO) == 0) {
            return ZERO_MONEY;
        }
        int daysLate = CommercialCalendar.daysBetween(dueDate, paymentDate);
        BigDecimal compFactor = compRate.toEffectiveForDays(daysLate);
        return overdueBase.multiply(compFactor, MC).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Computes incremental overdue compensatory interest for an unpaid single-payment purchase.
     *
     * <p>Accrues total compensatory interest from {@code purchaseDate} to {@code paymentDate}
     * and subtracts {@code originalInterest} already billed in the cut-off, floored at {@code 0.00}.</p>
     *
     * @param principal original single-payment purchase principal
     * @param originalInterest compensatory interest originally billed at cut-off
     * @param compRate agreed compensatory rate
     * @param purchaseDate purchase origination date
     * @param dueDate scheduled cut-off payment date
     * @param paymentDate effective collection or evaluation date
     * @return incremental overdue compensatory interest rounded to two decimal places ({@code HALF_UP})
     * @throws IllegalArgumentException if {@code principal <= 0} or {@code originalInterest < 0}
     */
    public BigDecimal calculateSinglePurchaseOverdueCompensatory(
            BigDecimal principal,
            BigDecimal originalInterest,
            InterestRate compRate,
            LocalDate purchaseDate,
            LocalDate dueDate,
            LocalDate paymentDate) {
        Objects.requireNonNull(principal, "Principal must not be null.");
        Objects.requireNonNull(originalInterest, "Original interest must not be null.");
        Objects.requireNonNull(compRate, "Compensatory rate must not be null.");
        Objects.requireNonNull(purchaseDate, "Purchase date must not be null.");
        Objects.requireNonNull(dueDate, "Due date must not be null.");
        Objects.requireNonNull(paymentDate, "Payment date must not be null.");
        if (principal.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Principal must be greater than zero.");
        }
        if (originalInterest.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Original interest must not be negative.");
        }
        if (!paymentDate.isAfter(dueDate)) {
            return ZERO_MONEY;
        }
        int totalDays = CommercialCalendar.daysBetween(purchaseDate, paymentDate);
        BigDecimal totalComp = calculateSinglePaymentInterest(principal, compRate, totalDays);
        BigDecimal delta = totalComp.subtract(originalInterest).setScale(2, RoundingMode.HALF_UP);
        return delta.compareTo(ZERO_MONEY) < 0 ? ZERO_MONEY : delta;
    }

    /**
     * Aggregates total outstanding debt across billed cut-offs (with mora), unbilled installments,
     * and unbilled single-payment purchases.
     *
     * @param unpaidCutoffsWithMora sum of unpaid {@code total_corte} plus accrued mora
     * @param unbilledInstallmentsAmount sum of {@code importe} for non-paid installments not yet billed in a cut-off
     * @param unbilledSinglePurchasesPrincipal sum of principal for active {@code PAGO_UNICO} purchases not yet billed
     * @return total outstanding exposure scaled to two decimal places
     */
    public BigDecimal calculateTotalDebt(
            BigDecimal unpaidCutoffsWithMora,
            BigDecimal unbilledInstallmentsAmount,
            BigDecimal unbilledSinglePurchasesPrincipal) {
        BigDecimal cutoffs = safeMoney(unpaidCutoffsWithMora);
        BigDecimal installments = safeMoney(unbilledInstallmentsAmount);
        BigDecimal singles = safeMoney(unbilledSinglePurchasesPrincipal);
        return cutoffs.add(installments).add(singles).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Computes remaining revolving credit availability floored at {@code 0.00}.
     *
     * @param creditLimit approved credit limit
     * @param totalDebt total outstanding debt
     * @return non-negative available credit amount
     */
    public BigDecimal calculateAvailableCredit(BigDecimal creditLimit, BigDecimal totalDebt) {
        BigDecimal limit = safeMoney(creditLimit);
        BigDecimal debt = safeMoney(totalDebt);
        BigDecimal remaining = limit.subtract(debt).setScale(2, RoundingMode.HALF_UP);
        return remaining.compareTo(ZERO_MONEY) < 0 ? ZERO_MONEY : remaining;
    }

    /**
     * Verifies that a customer has enough remaining credit availability to originate a new purchase.
     *
     * @param creditLimit approved credit limit
     * @param currentTotalDebt current outstanding exposure
     * @param newPurchaseAmount principal of the proposed credit purchase
     * @throws BusinessRuleViolationException if {@code newPurchaseAmount} exceeds available credit
     */
    public void validateCreditAvailability(
            BigDecimal creditLimit,
            BigDecimal currentTotalDebt,
            BigDecimal newPurchaseAmount) {
        Objects.requireNonNull(newPurchaseAmount, "New purchase amount must not be null.");
        BigDecimal available = calculateAvailableCredit(creditLimit, currentTotalDebt);
        BigDecimal proposed = newPurchaseAmount.setScale(2, RoundingMode.HALF_UP);
        if (proposed.compareTo(available) > 0) {
            throw new BusinessRuleViolationException(
                    "INSUFFICIENT_CREDIT_LINE",
                    "Purchase amount " + proposed + " exceeds available credit " + available + ".");
        }
    }

    private BigDecimal computeConstantInstallment(
            BigDecimal capitalizedPrincipal,
            BigDecimal tem,
            int installments) {
        if (tem.compareTo(BigDecimal.ZERO) == 0) {
            return capitalizedPrincipal.divide(BigDecimal.valueOf(installments), 2, RoundingMode.HALF_UP);
        }
        if (installments == 1) {
            BigDecimal interest = capitalizedPrincipal.multiply(tem, MC).setScale(2, RoundingMode.HALF_UP);
            return capitalizedPrincipal.add(interest).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal onePlusTemPowN = BigDecimal.ONE.add(tem, MC).pow(installments, MC);
        BigDecimal numerator = tem.multiply(onePlusTemPowN, MC);
        BigDecimal denominator = onePlusTemPowN.subtract(BigDecimal.ONE, MC);
        BigDecimal frc = numerator.divide(denominator, MC);
        return capitalizedPrincipal.multiply(frc, MC).setScale(2, RoundingMode.HALF_UP);
    }

    private List<InstallmentScheduleRow> buildScheduleRows(
            BigDecimal capitalizedPrincipal,
            BigDecimal tem,
            BigDecimal constantInstallment,
            LocalDate anchorDate,
            int installments) {
        List<InstallmentScheduleRow> rows = new ArrayList<>(installments);
        BigDecimal balance = capitalizedPrincipal;

        for (int k = 1; k <= installments; k++) {
            // Step from the original anchor date so month-end dates (e.g. Jan 31) do not drift after February.
            LocalDate dueDate = anchorDate.plusMonths(k);
            BigDecimal interest = tem.compareTo(BigDecimal.ZERO) == 0
                    ? ZERO_MONEY
                    : balance.multiply(tem, MC).setScale(2, RoundingMode.HALF_UP);

            BigDecimal principalPart;
            BigDecimal totalInstallment;
            BigDecimal nextBalance;

            if (k < installments) {
                BigDecimal candidatePrincipal = constantInstallment
                        .subtract(interest)
                        .setScale(2, RoundingMode.HALF_UP);
                if (candidatePrincipal.compareTo(balance) >= 0) {
                    principalPart = balance;
                    totalInstallment = principalPart.add(interest).setScale(2, RoundingMode.HALF_UP);
                    nextBalance = ZERO_MONEY;
                } else {
                    principalPart = candidatePrincipal;
                    totalInstallment = constantInstallment;
                    nextBalance = balance.subtract(principalPart).setScale(2, RoundingMode.HALF_UP);
                }
            } else {
                principalPart = balance;
                totalInstallment = principalPart.add(interest).setScale(2, RoundingMode.HALF_UP);
                nextBalance = ZERO_MONEY;
            }

            rows.add(new InstallmentScheduleRow(
                    k,
                    dueDate,
                    principalPart,
                    interest,
                    totalInstallment,
                    nextBalance));
            balance = nextBalance;
        }
        return rows;
    }

    private BigDecimal safeMoney(BigDecimal value) {
        return value == null ? ZERO_MONEY : value.setScale(2, RoundingMode.HALF_UP);
    }
}
