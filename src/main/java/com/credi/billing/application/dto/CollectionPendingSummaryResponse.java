package com.credi.billing.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Cash-desk collection summary for a customer's oldest unpaid cut-off statement.
 *
 * @param cutOffId oldest unpaid cut-off UUID
 * @param clientId customer UUID
 * @param clientCode store-scoped customer code
 * @param clientName customer full name
 * @param documentNumber customer identity document number
 * @param clientPhone customer phone or WhatsApp number
 * @param currency currency code
 * @param paymentDueDate scheduled payment due date
 * @param overdueDays overdue day count
 * @param creditLimit approved credit limit
 * @param availableCredit current available credit before payment
 * @param totalDueToday exact total due today including accrued mora
 * @param imputationBreakdown Art. 1257 C.C. imputation breakdown
 * @param projectedRemainingCutoffBalance remaining cut-off balance after full payment ({@code 0.00})
 * @param availableCreditAfterPayment projected available credit immediately after settling this statement
 * @param upcomingCutOffTotal total amount across upcoming statements not yet due
 * @param upcomingPaymentDueDate earliest payment date among upcoming statements, or {@code null}
 */
public record CollectionPendingSummaryResponse(
        UUID cutOffId,
        UUID clientId,
        String clientCode,
        String clientName,
        String documentNumber,
        String clientPhone,
        CurrencyCode currency,
        LocalDate paymentDueDate,
        int overdueDays,
        BigDecimal creditLimit,
        BigDecimal availableCredit,
        BigDecimal totalDueToday,
        PaymentAllocationBreakdownDto imputationBreakdown,
        BigDecimal projectedRemainingCutoffBalance,
        BigDecimal availableCreditAfterPayment,
        BigDecimal upcomingCutOffTotal,
        LocalDate upcomingPaymentDueDate) {

    /**
     * Backward-compatible constructor defaulting upcoming informational cut-off fields.
     *
     * @param cutOffId oldest unpaid cut-off UUID
     * @param clientId customer UUID
     * @param clientCode store-scoped customer code
     * @param clientName customer full name
     * @param documentNumber customer identity document number
     * @param clientPhone customer phone or WhatsApp number
     * @param currency currency code
     * @param paymentDueDate scheduled payment due date
     * @param overdueDays overdue day count
     * @param creditLimit approved credit limit
     * @param availableCredit current available credit before payment
     * @param totalDueToday exact total due today including accrued mora
     * @param imputationBreakdown Art. 1257 C.C. imputation breakdown
     * @param projectedRemainingCutoffBalance remaining cut-off balance after full payment
     * @param availableCreditAfterPayment projected available credit after settling this statement
     */
    public CollectionPendingSummaryResponse(
            UUID cutOffId,
            UUID clientId,
            String clientCode,
            String clientName,
            String documentNumber,
            String clientPhone,
            CurrencyCode currency,
            LocalDate paymentDueDate,
            int overdueDays,
            BigDecimal creditLimit,
            BigDecimal availableCredit,
            BigDecimal totalDueToday,
            PaymentAllocationBreakdownDto imputationBreakdown,
            BigDecimal projectedRemainingCutoffBalance,
            BigDecimal availableCreditAfterPayment) {
        this(
                cutOffId,
                clientId,
                clientCode,
                clientName,
                documentNumber,
                clientPhone,
                currency,
                paymentDueDate,
                overdueDays,
                creditLimit,
                availableCredit,
                totalDueToday,
                imputationBreakdown,
                projectedRemainingCutoffBalance,
                availableCreditAfterPayment,
                BigDecimal.ZERO.setScale(2),
                null);
    }
}
