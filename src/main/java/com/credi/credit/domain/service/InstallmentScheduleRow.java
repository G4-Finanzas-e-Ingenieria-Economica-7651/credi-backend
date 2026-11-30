package com.credi.credit.domain.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Single period row in a French-method amortization schedule produced by {@link FinancialEngine}.
 *
 * @param installmentNumber 1-based installment index
 * @param dueDate scheduled monthly payment due date
 * @param principal principal amortization component
 * @param interest compensatory interest component for the period
 * @param totalInstallment total installment amount ({@code principal + interest})
 * @param remainingBalance outstanding principal balance after payment ({@code 0.00} on final row)
 */
public record InstallmentScheduleRow(
        int installmentNumber,
        LocalDate dueDate,
        BigDecimal principal,
        BigDecimal interest,
        BigDecimal totalInstallment,
        BigDecimal remainingBalance) {

    /**
     * Validates mandatory monetary and date components of the schedule row.
     *
     * @param installmentNumber 1-based sequence index
     * @param dueDate payment due date
     * @param principal amortized principal
     * @param interest period interest
     * @param totalInstallment total payable installment
     * @param remainingBalance post-installment unpaid principal
     */
    public InstallmentScheduleRow {
        if (installmentNumber <= 0) {
            throw new IllegalArgumentException("Installment number must be positive.");
        }
        Objects.requireNonNull(dueDate, "Due date must not be null.");
        Objects.requireNonNull(principal, "Principal must not be null.");
        Objects.requireNonNull(interest, "Interest must not be null.");
        Objects.requireNonNull(totalInstallment, "Total installment must not be null.");
        Objects.requireNonNull(remainingBalance, "Remaining balance must not be null.");
    }
}
