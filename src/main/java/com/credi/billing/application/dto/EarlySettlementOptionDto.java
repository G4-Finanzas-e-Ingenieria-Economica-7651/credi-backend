package com.credi.billing.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Early settlement option for an unbilled single-payment purchase or upcoming cut-off statement.
 *
 * @param targetType obligation target discriminator ({@code COMPRA} or {@code CORTE})
 * @param targetId target purchase or cut-off UUID
 * @param ticketCode receipt ticket or statement identifier
 * @param description purchase or statement summary description
 * @param purchaseDate purchase origination date
 * @param scheduledDueDate scheduled payment due date
 * @param elapsedDays exact calendar days elapsed from {@code purchaseDate} to evaluation date
 * @param scheduledDays exact calendar days from {@code purchaseDate} to {@code scheduledDueDate}
 * @param capital collectible principal
 * @param accruedInterest compensatory interest accrued up to evaluation date
 * @param scheduledInterest compensatory interest projected at {@code scheduledDueDate}
 * @param savings interest savings achieved by settling on evaluation date
 * @param totalToPayToday exact settlement total ({@code capital + accruedInterest})
 */
public record EarlySettlementOptionDto(
        EarlySettlementTargetType targetType,
        UUID targetId,
        String ticketCode,
        String description,
        LocalDate purchaseDate,
        LocalDate scheduledDueDate,
        int elapsedDays,
        int scheduledDays,
        BigDecimal capital,
        BigDecimal accruedInterest,
        BigDecimal scheduledInterest,
        BigDecimal savings,
        BigDecimal totalToPayToday) {
}
