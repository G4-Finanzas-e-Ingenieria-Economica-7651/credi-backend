package com.credi.billing.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Itemized obligation inside a pending cut-off collection summary.
 *
 * @param ticketCode receipt ticket code
 * @param description purchase or installment description
 * @param itemType obligation discriminator ({@code COMPRA} or {@code CUOTA})
 * @param purchaseDate purchase origination date
 * @param dueDate scheduled cut-off payment date
 * @param originalDays elapsed days from purchase date to scheduled due date
 * @param overdueDays calendar days overdue past scheduled due date
 * @param capital collectible principal
 * @param originalCompensatory compensatory interest originally billed at cut-off
 * @param overdueCompensatory additional compensatory interest accrued past due date
 * @param totalDue item total due on evaluation date (excluding cut-off level mora)
 */
public record CollectionItemDetailDto(
        String ticketCode,
        String description,
        String itemType,
        LocalDate purchaseDate,
        LocalDate dueDate,
        int originalDays,
        int overdueDays,
        BigDecimal capital,
        BigDecimal originalCompensatory,
        BigDecimal overdueCompensatory,
        BigDecimal totalDue) {
}
