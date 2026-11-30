package com.credi.billing.application.dto;

import com.credi.billing.domain.model.CutoffStatus;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Complete printable billing cut-off statement including separated late-fee moratory interest.
 *
 * @param cutoffId cut-off statement UUID
 * @param storeName commercial name of the store
 * @param clientId customer UUID
 * @param clientCode store-scoped customer code
 * @param clientName customer full name
 * @param clientPhone customer phone or WhatsApp number
 * @param currency currency code
 * @param cutoffDateTime exact cycle closing timestamp
 * @param paymentDueDate scheduled payment due date
 * @param compAnnualRateDecimal agreed compensatory TEA
 * @param moraAnnualRateDecimal agreed moratory TEA
 * @param items chronological list of billed single-payment purchases and installments
 * @param lateFeeInterest separate moratory interest item calculated up to the evaluation date
 * @param totalPayable total due including moratory interest
 * @param status settlement status of the cut-off statement
 */
public record CutoffDetailResponse(
        UUID cutoffId,
        String storeName,
        UUID clientId,
        String clientCode,
        String clientName,
        String clientPhone,
        CurrencyCode currency,
        LocalDateTime cutoffDateTime,
        LocalDate paymentDueDate,
        BigDecimal compAnnualRateDecimal,
        BigDecimal moraAnnualRateDecimal,
        List<CutoffLineItemResponse> items,
        BigDecimal lateFeeInterest,
        BigDecimal totalPayable,
        CutoffStatus status) {
}
