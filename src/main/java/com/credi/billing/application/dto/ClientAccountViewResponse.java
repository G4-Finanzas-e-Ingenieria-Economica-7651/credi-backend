package com.credi.billing.application.dto;

import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Customer self-service portal home view payload returned by {@code GET /api/client/me/account}.
 *
 * @param storeName commercial name of the store holding the credit line
 * @param clientFirstName customer given names for personalized greeting
 * @param clientFullName customer full name
 * @param clientCode store-scoped customer code
 * @param documentNumber customer document number
 * @param currency contracted currency code
 * @param dueDate scheduled payment date of oldest unpaid statement, or latest statement date
 * @param overdueDays days overdue on oldest unpaid statement
 * @param totalDueToday total payable today including accrued mora
 * @param imputationBreakdown Art. 1257 C.C. breakdown of today's due total
 * @param creditLimit approved credit line limit
 * @param totalDebt total active credit exposure
 * @param availableCredit remaining credit availability
 * @param purchases chronological list of credit purchases and schedules
 * @param activeCondition active contracted credit terms
 * @param upcomingCutoffsTotal total amount across billed statements not yet due ({@code fechaPago > today})
 * @param nextUpcomingDueDate earliest due date among upcoming billed statements, or {@code null}
 * @param purchasesPage zero-based purchase page index
 * @param purchasesSize requested page size
 * @param purchasesTotalElements total number of customer purchases
 * @param purchasesTotalPages total number of purchase pages
 */
public record ClientAccountViewResponse(
        String storeName,
        String clientFirstName,
        String clientFullName,
        String clientCode,
        String documentNumber,
        CurrencyCode currency,
        LocalDate dueDate,
        int overdueDays,
        BigDecimal totalDueToday,
        PaymentAllocationBreakdownDto imputationBreakdown,
        BigDecimal creditLimit,
        BigDecimal totalDebt,
        BigDecimal availableCredit,
        List<AccountPurchaseItemResponse> purchases,
        CreditConditionDto activeCondition,
        BigDecimal upcomingCutoffsTotal,
        LocalDate nextUpcomingDueDate,
        int purchasesPage,
        int purchasesSize,
        long purchasesTotalElements,
        int purchasesTotalPages) {

    /**
     * Backward-compatible constructor defaulting upcoming and pagination metadata.
     *
     * @param storeName commercial name of the store holding the credit line
     * @param clientFirstName customer given names
     * @param clientFullName customer full name
     * @param clientCode store-scoped customer code
     * @param documentNumber customer document number
     * @param currency contracted currency code
     * @param dueDate scheduled payment date of oldest unpaid statement, or latest statement date
     * @param overdueDays days overdue on oldest unpaid statement
     * @param totalDueToday total payable today including accrued mora
     * @param imputationBreakdown Art. 1257 C.C. breakdown of today's due total
     * @param creditLimit approved credit line limit
     * @param totalDebt total active credit exposure
     * @param availableCredit remaining credit availability
     * @param purchases chronological list of credit purchases and schedules
     * @param activeCondition active contracted credit terms
     */
    public ClientAccountViewResponse(
            String storeName,
            String clientFirstName,
            String clientFullName,
            String clientCode,
            String documentNumber,
            CurrencyCode currency,
            LocalDate dueDate,
            int overdueDays,
            BigDecimal totalDueToday,
            PaymentAllocationBreakdownDto imputationBreakdown,
            BigDecimal creditLimit,
            BigDecimal totalDebt,
            BigDecimal availableCredit,
            List<AccountPurchaseItemResponse> purchases,
            CreditConditionDto activeCondition) {
        this(
                storeName,
                clientFirstName,
                clientFullName,
                clientCode,
                documentNumber,
                currency,
                dueDate,
                overdueDays,
                totalDueToday,
                imputationBreakdown,
                creditLimit,
                totalDebt,
                availableCredit,
                purchases,
                activeCondition,
                BigDecimal.ZERO.setScale(2),
                null,
                0,
                purchases != null ? Math.max(purchases.size(), 20) : 20,
                purchases != null ? purchases.size() : 0L,
                (purchases == null || purchases.isEmpty()) ? 0 : 1);
    }
}
