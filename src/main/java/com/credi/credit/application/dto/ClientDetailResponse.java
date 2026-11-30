package com.credi.credit.application.dto;

import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.DocumentType;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Full customer credit profile DTO including store scope and active credit condition parameters.
 *
 * @param id customer UUID
 * @param clientCode store-scoped customer code
 * @param documentType identity document type
 * @param documentNumber identity document number
 * @param firstName given names
 * @param lastName family names
 * @param fullName full name
 * @param phone phone number
 * @param address optional street address
 * @param username portal login username
 * @param status persisted customer status
 * @param healthStatus computed portfolio health indicator
 * @param currency contracted currency
 * @param creditLimit approved credit line
 * @param currentDebt total current debt including accrued mora
 * @param availableCredit remaining credit availability
 * @param overdueDays overdue day count
 * @param cutoffDay monthly cut-off day
 * @param paymentDay monthly payment day
 * @param maxInstallments maximum installments allowed
 * @param compAnnualEffectiveRateDecimal derived compensatory TEA
 * @param temEquivalente derived 30-day compensatory TEM (10 decimal precision)
 * @param storeId owning store UUID
 * @param storeName commercial name of the owning store
 * @param creditCondition active credit condition snapshot
 */
public record ClientDetailResponse(
        UUID id,
        String clientCode,
        DocumentType documentType,
        String documentNumber,
        String firstName,
        String lastName,
        String fullName,
        String phone,
        String address,
        String username,
        ClientStatus status,
        ClientHealthStatus healthStatus,
        CurrencyCode currency,
        BigDecimal creditLimit,
        BigDecimal currentDebt,
        BigDecimal availableCredit,
        int overdueDays,
        int cutoffDay,
        int paymentDay,
        int maxInstallments,
        BigDecimal compAnnualEffectiveRateDecimal,
        BigDecimal temEquivalente,
        UUID storeId,
        String storeName,
        CreditConditionDto creditCondition) {
}
