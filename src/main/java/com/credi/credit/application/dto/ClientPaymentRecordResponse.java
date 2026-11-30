package com.credi.credit.application.dto;

import com.credi.billing.domain.model.PaymentMethod;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Historical customer payment record returned in account statements and the client self-service portal.
 *
 * @param paymentId payment UUID
 * @param cutoffDate cut-off timestamp of the settled statement
 * @param paymentDateTime collection timestamp
 * @param currency currency code
 * @param totalAmount total amount settled
 * @param mora portion allocated first to moratory interest
 * @param interesCompensatorio portion allocated second to compensatory interest
 * @param capital portion allocated third to capital
 * @param paymentMethod tender method used
 * @param operationNumber electronic operation code or {@code null} for cash
 * @param receiptCode sequential human-readable receipt code (e.g. {@code PAG-0001})
 */
public record ClientPaymentRecordResponse(
        UUID paymentId,
        LocalDateTime cutoffDate,
        LocalDateTime paymentDateTime,
        CurrencyCode currency,
        BigDecimal totalAmount,
        BigDecimal mora,
        BigDecimal interesCompensatorio,
        BigDecimal capital,
        PaymentMethod paymentMethod,
        String operationNumber,
        String receiptCode) {

    /**
     * Backward-compatible constructor defaulting {@code receiptCode} to {@code null}.
     *
     * @param paymentId payment UUID
     * @param cutoffDate cut-off timestamp of the settled statement
     * @param paymentDateTime collection timestamp
     * @param currency currency code
     * @param totalAmount total amount settled
     * @param mora portion allocated first to moratory interest
     * @param interesCompensatorio portion allocated second to compensatory interest
     * @param capital portion allocated third to capital
     * @param paymentMethod tender method used
     * @param operationNumber electronic operation code or {@code null} for cash
     */
    public ClientPaymentRecordResponse(
            UUID paymentId,
            LocalDateTime cutoffDate,
            LocalDateTime paymentDateTime,
            CurrencyCode currency,
            BigDecimal totalAmount,
            BigDecimal mora,
            BigDecimal interesCompensatorio,
            BigDecimal capital,
            PaymentMethod paymentMethod,
            String operationNumber) {
        this(
                paymentId,
                cutoffDate,
                paymentDateTime,
                currency,
                totalAmount,
                mora,
                interesCompensatorio,
                capital,
                paymentMethod,
                operationNumber,
                null);
    }
}
