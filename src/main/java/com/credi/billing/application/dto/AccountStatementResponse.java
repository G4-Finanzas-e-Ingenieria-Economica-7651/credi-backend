package com.credi.billing.application.dto;

import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Comprehensive merchant-side customer account statement payload.
 *
 * @param client customer summary with live balances and visual health status
 * @param storeName commercial store name
 * @param queryDate evaluation date in Lima time
 * @param overdueDays overdue day count on oldest unpaid statement
 * @param cutOffDateTime timestamp of the active or latest cut-off statement
 * @param paymentDueDate scheduled payment due date of the active or latest statement
 * @param statusBadge human-readable Spanish portfolio status badge
 * @param totalDueToday aggregate amount due today across unpaid statements
 * @param statementBaseTotal base cut-off total excluding accrued moratory interest
 * @param imputationBreakdown Art. 1257 C.C. breakdown (mora, compensatory interest, principal, total)
 * @param creditLine approved revolving credit limit
 * @param totalDebt total active credit exposure
 * @param availableCredit remaining credit availability
 * @param oldestUnpaidCutOffId oldest unpaid cut-off UUID ready for collection, or {@code null}
 * @param activeCondition active credit condition snapshot
 * @param purchases chronological purchase list with installment schedules
 * @param payments chronological payment history receipts
 * @param upcomingCutoffsTotal total amount across billed statements not yet due ({@code fechaPago > today})
 * @param nextUpcomingDueDate earliest due date among upcoming billed statements, or {@code null}
 * @param purchasesPage zero-based purchase page index
 * @param purchasesSize requested page size
 * @param purchasesTotalElements total number of customer purchases
 * @param purchasesTotalPages total number of purchase pages
 * @param projectedUpcomingTotal amount due on the nearest future date, adding issued statements,
 *     unbilled installments and unbilled single payments
 * @param projectedUpcomingDueDate nearest future due date, or {@code null}
 * @param projectedUpcomingItemCount number of obligations due on that date
 */
public record AccountStatementResponse(
        ClientSummaryResponse client,
        String storeName,
        LocalDate queryDate,
        int overdueDays,
        LocalDateTime cutOffDateTime,
        LocalDate paymentDueDate,
        String statusBadge,
        BigDecimal totalDueToday,
        BigDecimal statementBaseTotal,
        PaymentAllocationBreakdownDto imputationBreakdown,
        BigDecimal creditLine,
        BigDecimal totalDebt,
        BigDecimal availableCredit,
        UUID oldestUnpaidCutOffId,
        CreditConditionDto activeCondition,
        List<AccountPurchaseItemResponse> purchases,
        List<ClientPaymentRecordResponse> payments,
        BigDecimal upcomingCutoffsTotal,
        LocalDate nextUpcomingDueDate,
        int purchasesPage,
        int purchasesSize,
        long purchasesTotalElements,
        int purchasesTotalPages,
        BigDecimal projectedUpcomingTotal,
        LocalDate projectedUpcomingDueDate,
        int projectedUpcomingItemCount) {

    /**
     * Backward-compatible constructor without projected upcoming figures.
     *
     * @param client customer summary
     * @param storeName commercial store name
     * @param queryDate evaluation date
     * @param overdueDays overdue day count
     * @param cutOffDateTime statement cut-off timestamp
     * @param paymentDueDate statement payment due date
     * @param statusBadge portfolio status badge
     * @param totalDueToday amount due today
     * @param statementBaseTotal base cut-off total
     * @param imputationBreakdown Art. 1257 C.C. breakdown
     * @param creditLine approved credit limit
     * @param totalDebt total active exposure
     * @param availableCredit remaining availability
     * @param oldestUnpaidCutOffId oldest unpaid cut-off UUID
     * @param activeCondition active credit condition snapshot
     * @param purchases purchase list
     * @param payments payment history
     * @param upcomingCutoffsTotal billed statements not yet due
     * @param nextUpcomingDueDate earliest upcoming statement due date
     * @param purchasesPage purchase page index
     * @param purchasesSize page size
     * @param purchasesTotalElements total purchases
     * @param purchasesTotalPages total purchase pages
     */
    public AccountStatementResponse(
            ClientSummaryResponse client,
            String storeName,
            LocalDate queryDate,
            int overdueDays,
            LocalDateTime cutOffDateTime,
            LocalDate paymentDueDate,
            String statusBadge,
            BigDecimal totalDueToday,
            BigDecimal statementBaseTotal,
            PaymentAllocationBreakdownDto imputationBreakdown,
            BigDecimal creditLine,
            BigDecimal totalDebt,
            BigDecimal availableCredit,
            UUID oldestUnpaidCutOffId,
            CreditConditionDto activeCondition,
            List<AccountPurchaseItemResponse> purchases,
            List<ClientPaymentRecordResponse> payments,
            BigDecimal upcomingCutoffsTotal,
            LocalDate nextUpcomingDueDate,
            int purchasesPage,
            int purchasesSize,
            long purchasesTotalElements,
            int purchasesTotalPages) {
        this(client, storeName, queryDate, overdueDays, cutOffDateTime, paymentDueDate, statusBadge,
                totalDueToday, statementBaseTotal, imputationBreakdown, creditLine, totalDebt, availableCredit,
                oldestUnpaidCutOffId, activeCondition, purchases, payments, upcomingCutoffsTotal,
                nextUpcomingDueDate, purchasesPage, purchasesSize, purchasesTotalElements, purchasesTotalPages,
                upcomingCutoffsTotal, nextUpcomingDueDate, 0);
    }

    /**
     * Backward-compatible constructor defaulting upcoming and pagination metadata.
     *
     * @param client customer summary with live balances and visual health status
     * @param storeName commercial store name
     * @param queryDate evaluation date in Lima time
     * @param overdueDays overdue day count on oldest unpaid statement
     * @param cutOffDateTime timestamp of the active or latest cut-off statement
     * @param paymentDueDate scheduled payment due date of the active or latest statement
     * @param statusBadge human-readable Spanish portfolio status badge
     * @param totalDueToday aggregate amount due today across unpaid statements
     * @param statementBaseTotal base cut-off total excluding accrued moratory interest
     * @param imputationBreakdown Art. 1257 C.C. breakdown
     * @param creditLine approved revolving credit limit
     * @param totalDebt total active credit exposure
     * @param availableCredit remaining credit availability
     * @param oldestUnpaidCutOffId oldest unpaid cut-off UUID ready for collection, or {@code null}
     * @param activeCondition active credit condition snapshot
     * @param purchases chronological purchase list with installment schedules
     * @param payments chronological payment history receipts
     */
    public AccountStatementResponse(
            ClientSummaryResponse client,
            String storeName,
            LocalDate queryDate,
            int overdueDays,
            LocalDateTime cutOffDateTime,
            LocalDate paymentDueDate,
            String statusBadge,
            BigDecimal totalDueToday,
            BigDecimal statementBaseTotal,
            PaymentAllocationBreakdownDto imputationBreakdown,
            BigDecimal creditLine,
            BigDecimal totalDebt,
            BigDecimal availableCredit,
            UUID oldestUnpaidCutOffId,
            CreditConditionDto activeCondition,
            List<AccountPurchaseItemResponse> purchases,
            List<ClientPaymentRecordResponse> payments) {
        this(
                client,
                storeName,
                queryDate,
                overdueDays,
                cutOffDateTime,
                paymentDueDate,
                statusBadge,
                totalDueToday,
                statementBaseTotal,
                imputationBreakdown,
                creditLine,
                totalDebt,
                availableCredit,
                oldestUnpaidCutOffId,
                activeCondition,
                purchases,
                payments,
                BigDecimal.ZERO.setScale(2),
                null,
                0,
                purchases != null ? Math.max(purchases.size(), 20) : 20,
                purchases != null ? purchases.size() : 0L,
                (purchases == null || purchases.isEmpty()) ? 0 : 1);
    }
}
