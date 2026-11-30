package com.credi.billing.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Store-wide billing cycle overview returned by {@code GET /api/store/cutoffs} and generation endpoints.
 *
 * @param cycleDateTime selected cycle cut-off timestamp
 * @param paymentDueDate scheduled cycle payment due date
 * @param availableCycles list of available cut-off cycle dates ({@code YYYY-MM-DD}) sorted newest first
 * @param generatedListsCount number of client cut-off statements in this cycle
 * @param totalReceivable aggregate unpaid amount receivable in this cycle
 * @param currency display currency code
 * @param clients customer cut-off summary rows
 */
public record CutoffOverviewResponse(
        LocalDateTime cycleDateTime,
        LocalDate paymentDueDate,
        List<String> availableCycles,
        int generatedListsCount,
        BigDecimal totalReceivable,
        CurrencyCode currency,
        List<CutoffClientEntryResponse> clients) {
}
