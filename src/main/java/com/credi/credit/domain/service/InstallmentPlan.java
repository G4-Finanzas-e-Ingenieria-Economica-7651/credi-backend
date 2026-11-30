package com.credi.credit.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Complete French-method financing plan including grace capitalization and amortization schedule.
 *
 * @param initialPrincipal original purchase credit principal
 * @param graceDays exact calendar days between purchase date and cycle payment date
 * @param graceInterest interest accrued during the total grace period ({@code capitalizedPrincipal - initialPrincipal})
 * @param capitalizedPrincipal capitalized principal {@code P'} entering the amortization table
 * @param monthlyEffectiveRate 30-day effective monthly rate ({@code TEM}) rounded to 10 decimals
 * @param cutOffDateTime resolved billing cycle cut-off timestamp
 * @param cyclePaymentDate billing cycle payment date marking end of total grace
 * @param firstInstallmentDueDate scheduled due date of installment 1
 * @param installments total number of scheduled installments
 * @param constantInstallment constant French installment amount {@code R}
 * @param totalInterest total financing interest including grace capitalization and scheduled interest
 * @param totalPayable sum of all installment amounts
 * @param schedule immutable ordered list of installment rows
 */
public record InstallmentPlan(
        BigDecimal initialPrincipal,
        int graceDays,
        BigDecimal graceInterest,
        BigDecimal capitalizedPrincipal,
        BigDecimal monthlyEffectiveRate,
        LocalDateTime cutOffDateTime,
        LocalDate cyclePaymentDate,
        LocalDate firstInstallmentDueDate,
        int installments,
        BigDecimal constantInstallment,
        BigDecimal totalInterest,
        BigDecimal totalPayable,
        List<InstallmentScheduleRow> schedule) {

    /**
     * Validates and defensively copies the installment schedule rows.
     *
     * @param initialPrincipal original purchase amount
     * @param graceDays total grace days
     * @param graceInterest capitalized grace interest
     * @param capitalizedPrincipal capitalized principal
     * @param monthlyEffectiveRate TEM rounded to 10 decimals
     * @param cutOffDateTime cycle cut-off timestamp
     * @param cyclePaymentDate cycle payment date
     * @param firstInstallmentDueDate due date of installment 1
     * @param installments installment count
     * @param constantInstallment constant monthly installment
     * @param totalInterest total financing interest including grace and scheduled interest
     * @param totalPayable aggregate schedule payments
     * @param schedule ordered schedule rows
     */
    public InstallmentPlan {
        Objects.requireNonNull(initialPrincipal, "Initial principal must not be null.");
        Objects.requireNonNull(capitalizedPrincipal, "Capitalized principal must not be null.");
        Objects.requireNonNull(monthlyEffectiveRate, "Monthly effective rate must not be null.");
        Objects.requireNonNull(cutOffDateTime, "Cut-off timestamp must not be null.");
        Objects.requireNonNull(cyclePaymentDate, "Cycle payment date must not be null.");
        Objects.requireNonNull(firstInstallmentDueDate, "First installment due date must not be null.");
        Objects.requireNonNull(schedule, "Schedule rows must not be null.");
        schedule = List.copyOf(schedule);
    }
}
