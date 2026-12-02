package com.credi.credit.application.dto;

import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.DocumentType;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Customer credit portfolio summary DTO returned for listing, POS selection, and collection searches.
 *
 * @param id customer UUID
 * @param clientCode store-scoped customer code such as {@code CLI-001}
 * @param documentType identity document type
 * @param documentNumber identity document number
 * @param firstName customer given names
 * @param lastName customer family names
 * @param fullName full customer name
 * @param phone contact or WhatsApp phone number
 * @param address optional residential address
 * @param username linked portal login identifier
 * @param status persisted customer status
 * @param healthStatus computed portfolio health indicator
 * @param currency contracted credit currency
 * @param creditLimit approved credit limit
 * @param currentDebt total active credit exposure including accrued mora
 * @param availableCredit remaining credit availability floored at {@code 0.00}
 * @param overdueDays current days past due on the oldest unpaid cut-off statement
 * @param cutoffDay monthly billing cut-off day
 * @param paymentDay monthly scheduled payment day
 * @param maxInstallments maximum permitted installments per purchase
 * @param compAnnualEffectiveRateDecimal derived compensatory TEA
 * @param temEquivalente derived 30-day compensatory TEM (10 decimal precision)
 * @param totalDueToday amount collectible today (due/overdue statements with mora and overdue interest)
 */
public record ClientSummaryResponse(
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
        BigDecimal totalDueToday) {

    /**
     * Backward-compatible constructor defaulting the amount due today to zero.
     *
     * @param id unique client identifier
     * @param clientCode tenant-scoped client code
     * @param documentType identity document type
     * @param documentNumber identity document number
     * @param firstName given names
     * @param lastName family names
     * @param fullName full display name
     * @param phone contact phone
     * @param address contact address
     * @param username portal login identifier
     * @param status account status
     * @param healthStatus portfolio health indicator
     * @param currency credit currency
     * @param creditLimit approved credit line
     * @param currentDebt total active exposure
     * @param availableCredit remaining availability
     * @param overdueDays days overdue
     * @param cutoffDay monthly cut-off day
     * @param paymentDay monthly payment day
     * @param maxInstallments maximum installments per purchase
     * @param compAnnualEffectiveRateDecimal derived compensatory TEA
     * @param temEquivalente derived 30-day compensatory TEM
     */
    public ClientSummaryResponse(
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
            BigDecimal temEquivalente) {
        this(id, clientCode, documentType, documentNumber, firstName, lastName, fullName, phone, address,
                username, status, healthStatus, currency, creditLimit, currentDebt, availableCredit,
                overdueDays, cutoffDay, paymentDay, maxInstallments, compAnnualEffectiveRateDecimal,
                temEquivalente, BigDecimal.ZERO.setScale(2));
    }
}
