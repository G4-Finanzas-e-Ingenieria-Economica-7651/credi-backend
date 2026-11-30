package com.credi.credit.application.dto;

import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Registered credit purchase receipt returned by point-of-sale creation and listing endpoints.
 *
 * @param id purchase UUID
 * @param ticketCode sequential ticket code such as {@code REC-9011}
 * @param summaryDescription concise summary of purchased items
 * @param purchaseDateTime Lima purchase timestamp
 * @param currency purchase currency code
 * @param modality single payment or installment financing modality
 * @param installments contracted installment count
 * @param totalCredit total credit principal
 * @param status settlement lifecycle status
 * @param firstPaymentDate scheduled first payment or cycle payment due date
 * @param constantInstallment constant monthly installment amount when financed in installments
 * @param graceDays total grace days when financed in installments
 * @param newAvailableCredit updated customer credit availability after registering this purchase
 * @param details itemized product lines
 * @param schedule generated installment schedule when financed in installments
 */
public record PurchaseRecordResponse(
        UUID id,
        String ticketCode,
        String summaryDescription,
        LocalDateTime purchaseDateTime,
        CurrencyCode currency,
        PurchaseModality modality,
        int installments,
        BigDecimal totalCredit,
        PurchaseStatus status,
        LocalDate firstPaymentDate,
        BigDecimal constantInstallment,
        Integer graceDays,
        BigDecimal newAvailableCredit,
        List<PurchaseDetailLineResponse> details,
        List<InstallmentScheduleItemResponse> schedule) {
}
