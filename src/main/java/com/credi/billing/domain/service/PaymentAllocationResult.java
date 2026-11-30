package com.credi.billing.domain.service;

import com.credi.billing.domain.model.PaymentMethod;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Legal payment imputation breakdown produced under Art. 1221 and Art. 1257 of the Peruvian Civil Code.
 *
 * @param totalPaid total amount settled for the cut-off statement
 * @param moratoryInterestAllocated amount imputed first to overdue moratory interest
 * @param compensatoryInterestAllocated amount imputed second to compensatory interest
 * @param capitalAllocated amount imputed third to principal
 * @param paymentMethod validated tender method
 * @param operationNumber normalized electronic operation code, or {@code null} for cash
 */
public record PaymentAllocationResult(
        BigDecimal totalPaid,
        BigDecimal moratoryInterestAllocated,
        BigDecimal compensatoryInterestAllocated,
        BigDecimal capitalAllocated,
        PaymentMethod paymentMethod,
        String operationNumber) {

    /**
     * Validates that all monetary components and payment method are present.
     *
     * @param totalPaid total settled amount
     * @param moratoryInterestAllocated allocated moratory interest
     * @param compensatoryInterestAllocated allocated compensatory interest
     * @param capitalAllocated allocated principal
     * @param paymentMethod tender method
     * @param operationNumber electronic operation number or {@code null}
     */
    public PaymentAllocationResult {
        Objects.requireNonNull(totalPaid, "Total paid must not be null.");
        Objects.requireNonNull(moratoryInterestAllocated, "Allocated moratory interest must not be null.");
        Objects.requireNonNull(compensatoryInterestAllocated, "Allocated compensatory interest must not be null.");
        Objects.requireNonNull(capitalAllocated, "Allocated capital must not be null.");
        Objects.requireNonNull(paymentMethod, "Payment method must not be null.");
    }
}
