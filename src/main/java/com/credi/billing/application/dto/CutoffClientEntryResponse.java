package com.credi.billing.application.dto;

import com.credi.credit.application.dto.ClientHealthStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Customer row inside a billing cut-off cycle overview.
 *
 * @param cutoffId cut-off statement UUID
 * @param clientId customer UUID
 * @param clientCode store-scoped customer code
 * @param clientName customer full name
 * @param healthStatus portfolio health indicator
 * @param dueDate scheduled payment due date
 * @param totalDue total payable including accrued mora up to the evaluation date
 * @param status statement status or {@code BLOQUEADO} when the customer is blocked
 */
public record CutoffClientEntryResponse(
        UUID cutoffId,
        UUID clientId,
        String clientCode,
        String clientName,
        ClientHealthStatus healthStatus,
        LocalDate dueDate,
        BigDecimal totalDue,
        String status) {
}
