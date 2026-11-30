package com.credi.billing.application.dto;

import com.credi.billing.domain.model.PaymentMethod;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Official printable settlement receipt returned after recording a full cut-off payment.
 *
 * @param paymentId persisted payment UUID
 * @param cutOffId settled cut-off statement UUID
 * @param storeName commercial store name
 * @param clientId customer UUID
 * @param clientCode store-scoped customer code
 * @param clientName customer full name
 * @param documentNumber customer identity document number
 * @param currency currency code
 * @param paymentDateTime Lima collection timestamp
 * @param paymentMethod validated tender method
 * @param operationNumber electronic operation reference or {@code null}
 * @param allocation Art. 1257 C.C. legal imputation breakdown
 * @param remainingCutoffBalance remaining statement balance ({@code 0.00})
 * @param availableCreditAfterPayment refreshed customer credit availability after settlement
 * @param receiptCode sequential human-readable receipt code (e.g. {@code PAG-0001})
 */
public record PaymentReceiptResponse(
        UUID paymentId,
        UUID cutOffId,
        String storeName,
        UUID clientId,
        String clientCode,
        String clientName,
        String documentNumber,
        CurrencyCode currency,
        LocalDateTime paymentDateTime,
        PaymentMethod paymentMethod,
        String operationNumber,
        PaymentAllocationBreakdownDto allocation,
        BigDecimal remainingCutoffBalance,
        BigDecimal availableCreditAfterPayment,
        String receiptCode) {

    /**
     * Backward-compatible constructor defaulting {@code receiptCode} to {@code null}.
     *
     * @param paymentId persisted payment UUID
     * @param cutOffId settled cut-off statement UUID
     * @param storeName commercial store name
     * @param clientId customer UUID
     * @param clientCode store-scoped customer code
     * @param clientName customer full name
     * @param documentNumber customer identity document number
     * @param currency currency code
     * @param paymentDateTime Lima collection timestamp
     * @param paymentMethod validated tender method
     * @param operationNumber electronic operation reference or {@code null}
     * @param allocation Art. 1257 C.C. legal imputation breakdown
     * @param remainingCutoffBalance remaining statement balance
     * @param availableCreditAfterPayment refreshed customer credit availability after settlement
     */
    public PaymentReceiptResponse(
            UUID paymentId,
            UUID cutOffId,
            String storeName,
            UUID clientId,
            String clientCode,
            String clientName,
            String documentNumber,
            CurrencyCode currency,
            LocalDateTime paymentDateTime,
            PaymentMethod paymentMethod,
            String operationNumber,
            PaymentAllocationBreakdownDto allocation,
            BigDecimal remainingCutoffBalance,
            BigDecimal availableCreditAfterPayment) {
        this(
                paymentId,
                cutOffId,
                storeName,
                clientId,
                clientCode,
                clientName,
                documentNumber,
                currency,
                paymentDateTime,
                paymentMethod,
                operationNumber,
                allocation,
                remainingCutoffBalance,
                availableCreditAfterPayment,
                null);
    }
}
