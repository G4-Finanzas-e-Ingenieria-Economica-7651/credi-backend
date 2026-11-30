package com.credi.credit.application.dto;

import com.credi.credit.domain.model.InstallmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Single period row inside simulated, purchased, or billed installment schedules
 * (including period {@code 0} when representing total grace capitalization).
 *
 * @param period 0 for total grace capitalization row, or 1-based installment sequence index
 * @param dueDate cycle end date for grace or scheduled monthly due date
 * @param isGrace {@code true} when representing the initial total-grace capitalization row
 * @param interest compensatory interest portion (or capitalized grace interest on period 0)
 * @param amortization principal amortization portion ({@code 0.00} on grace row)
 * @param payment total installment amount due ({@code 0.00} on grace row)
 * @param balance remaining principal balance ({@code 0.00} on final installment)
 * @param status optional persisted installment settlement status
 */
public record InstallmentScheduleItemResponse(
        int period,
        LocalDate dueDate,
        boolean isGrace,
        BigDecimal interest,
        BigDecimal amortization,
        BigDecimal payment,
        BigDecimal balance,
        InstallmentStatus status) {
}
