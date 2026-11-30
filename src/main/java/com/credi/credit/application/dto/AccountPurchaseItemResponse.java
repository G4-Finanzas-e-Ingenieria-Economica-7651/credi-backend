package com.credi.credit.application.dto;

import com.credi.credit.domain.model.PurchaseModality;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Purchase summary row embedded inside customer account statements and client portal views.
 *
 * @param id purchase UUID
 * @param ticketCode receipt ticket code
 * @param purchaseDate purchase timestamp
 * @param summaryDescription concise purchase summary
 * @param modality purchase financing modality
 * @param totalCredit credit principal amount
 * @param installments contracted installment count
 * @param constantInstallment constant monthly installment for {@code CUOTAS} purchases
 * @param singlePaymentTotalWithInterest projected principal plus compensatory interest for {@code PAGO_UNICO}
 * @param singlePaymentDueDate scheduled cycle payment date for {@code PAGO_UNICO}
 * @param nextDueDate next unpaid installment due date for {@code CUOTAS}
 * @param overdueInstallmentNumber 1-based installment index currently past due, if any
 * @param statusLabel Spanish status badge text
 * @param schedule ordered installment schedule for {@code CUOTAS} purchases
 */
public record AccountPurchaseItemResponse(
        UUID id,
        String ticketCode,
        LocalDateTime purchaseDate,
        String summaryDescription,
        PurchaseModality modality,
        BigDecimal totalCredit,
        int installments,
        BigDecimal constantInstallment,
        BigDecimal singlePaymentTotalWithInterest,
        LocalDate singlePaymentDueDate,
        LocalDate nextDueDate,
        Integer overdueInstallmentNumber,
        String statusLabel,
        List<InstallmentScheduleItemResponse> schedule) {
}
