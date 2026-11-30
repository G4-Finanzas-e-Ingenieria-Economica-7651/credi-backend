package com.credi.billing.application.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Chronological line item inside a customer's billing cut-off statement.
 *
 * @param purchaseDate purchase registration timestamp
 * @param ticketCode receipt ticket code such as {@code REC-8840}
 * @param description purchase item summary description
 * @param modalityLabel formatted Spanish modality and elapsed day or installment label
 * @param principal principal component
 * @param interest compensatory interest component
 * @param total collectible line total
 * @param elapsedDays exact elapsed days for single-payment purchases, or {@code null} for installments
 */
public record CutoffLineItemResponse(
        LocalDateTime purchaseDate,
        String ticketCode,
        String description,
        String modalityLabel,
        BigDecimal principal,
        BigDecimal interest,
        BigDecimal total,
        Integer elapsedDays) {
}
