package com.credi.credit.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Complete French-method installment simulation result with total grace capitalization.
 *
 * @param currency simulated currency code
 * @param firstPaymentDate scheduled due date of installment 1
 * @param cutOffDateTime resolved billing cycle cut-off timestamp
 * @param graceDays exact calendar days between purchase date and billing cycle payment date
 * @param tem 30-day effective monthly rate (10 decimal precision)
 * @param capitalizedPrincipal capitalized principal entering the French amortization schedule
 * @param constantInstallment constant monthly installment amount
 * @param totalPayable total amount payable across all installments
 * @param totalInterest total compensatory interest across all installments
 * @param formulaSummary transparent mathematical summary of grace capitalization and French FRC
 * @param schedule ordered schedule including grace period row (period 0) and monthly installments
 * @param tcea annual TCEA from dated cash flows, stored at ten decimals
 * @param displayRates percentage strings rounded directly from the computed rates
 */
public record InstallmentSimulationResponse(
        CurrencyCode currency,
        LocalDate firstPaymentDate,
        LocalDateTime cutOffDateTime,
        int graceDays,
        BigDecimal tem,
        BigDecimal capitalizedPrincipal,
        BigDecimal constantInstallment,
        BigDecimal totalPayable,
        BigDecimal totalInterest,
        String formulaSummary,
        List<InstallmentScheduleItemResponse> schedule,
        BigDecimal tcea,
        DisplayRates displayRates) {

    /**
     * Rates in percentage units rounded directly for display.
     * @param tea annual effective rate
     * @param tem monthly effective rate
     * @param tcea annual financing cost
     */
    public record DisplayRates(String tea, String tem, String tcea) {
    }

    /**
     * Adapts a legacy response without direct display rates.
     * @param currency simulated currency
     * @param firstPaymentDate first installment date
     * @param cutOffDateTime cycle cutoff
     * @param graceDays days before amortization
     * @param tem stored monthly rate
     * @param capitalizedPrincipal principal after grace
     * @param constantInstallment regular payment
     * @param totalPayable sum of payments
     * @param totalInterest sum of interest
     * @param formulaSummary formula text
     * @param schedule dated payments
     * @param tcea stored annual cost
     */
    public InstallmentSimulationResponse(
            CurrencyCode currency,
            LocalDate firstPaymentDate,
            LocalDateTime cutOffDateTime,
            int graceDays,
            BigDecimal tem,
            BigDecimal capitalizedPrincipal,
            BigDecimal constantInstallment,
            BigDecimal totalPayable,
            BigDecimal totalInterest,
            String formulaSummary,
            List<InstallmentScheduleItemResponse> schedule,
            BigDecimal tcea) {
        this(currency, firstPaymentDate, cutOffDateTime, graceDays, tem, capitalizedPrincipal, constantInstallment,
                totalPayable, totalInterest, formulaSummary, schedule, tcea, null);
    }

    /**
     * Backward-compatible constructor without TCEA.
     *
     * @param currency simulated currency code
     * @param firstPaymentDate scheduled due date of installment 1
     * @param cutOffDateTime resolved billing cycle cut-off timestamp
     * @param graceDays grace days until the cycle payment date
     * @param tem 30-day effective monthly rate
     * @param capitalizedPrincipal capitalized principal
     * @param constantInstallment constant monthly installment amount
     * @param totalPayable total amount payable
     * @param totalInterest total compensatory interest
     * @param formulaSummary mathematical summary
     * @param schedule ordered schedule rows
     */
    public InstallmentSimulationResponse(
            CurrencyCode currency,
            LocalDate firstPaymentDate,
            LocalDateTime cutOffDateTime,
            int graceDays,
            BigDecimal tem,
            BigDecimal capitalizedPrincipal,
            BigDecimal constantInstallment,
            BigDecimal totalPayable,
            BigDecimal totalInterest,
            String formulaSummary,
            List<InstallmentScheduleItemResponse> schedule) {
        this(currency, firstPaymentDate, cutOffDateTime, graceDays, tem, capitalizedPrincipal,
                constantInstallment, totalPayable, totalInterest, formulaSummary, schedule, null);
    }
}
