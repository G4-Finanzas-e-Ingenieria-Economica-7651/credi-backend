package com.credi.billing.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Cash-desk collection summary for a customer's oldest unpaid cut-off statement and early settlement options.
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
 * @param totalDueToday exact total due today including overdue compensatory and accrued mora
 * @param imputationBreakdown Art. 1257 C.C. imputation breakdown
 * @param projectedRemainingCutoffBalance remaining cut-off balance after full payment ({@code 0.00})
 * @param availableCreditAfterPayment projected available credit immediately after settling this statement
 * @param upcomingCutOffTotal total amount across upcoming statements not yet due
 * @param upcomingPaymentDueDate earliest payment date among upcoming statements, or {@code null}
 * @param evaluationDate effective date used to evaluate overdue charges and early settlement options
 * @param compensatoryRateLabel formatted compensatory rate badge label
 * @param moratoryRateLabel formatted moratory rate badge label
 * @param originalCompensatoryInterest compensatory interest originally billed at cut-off
 * @param overdueCompensatoryInterest additional compensatory interest accrued past due date
 * @param items itemized obligations inside the due/overdue cut-off statement
 * @param earlySettlementOptions eligible unbilled purchases and upcoming statements for early settlement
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
        LocalDate upcomingPaymentDueDate,
        LocalDate evaluationDate,
        String compensatoryRateLabel,
        String moratoryRateLabel,
        BigDecimal originalCompensatoryInterest,
        BigDecimal overdueCompensatoryInterest,
        List<CollectionItemDetailDto> items,
        List<EarlySettlementOptionDto> earlySettlementOptions) {

    /**
     * Backward-compatible constructor defaulting detailed rate, item, and early-settlement fields.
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
     * @param availableCreditAfterPayment projected available credit immediately after settling this statement
     * @param upcomingCutOffTotal total amount across upcoming statements not yet due
     * @param upcomingPaymentDueDate earliest payment date among upcoming statements, or {@code null}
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
            BigDecimal availableCreditAfterPayment,
            BigDecimal upcomingCutOffTotal,
            LocalDate upcomingPaymentDueDate) {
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
                upcomingCutOffTotal,
                upcomingPaymentDueDate,
                null,
                null,
                null,
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                List.of(),
                List.of());
    }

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
                BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                null);
    }
}
