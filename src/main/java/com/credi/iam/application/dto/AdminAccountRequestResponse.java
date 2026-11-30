package com.credi.iam.application.dto;

import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Administrative view of a password recovery or account closure request.
 *
 * @param id account request UUID
 * @param trackingCode public tracking code ({@code SOL-2026-XXXX})
 * @param type request category
 * @param identifier login identifier submitted with the request
 * @param userId linked user UUID if resolved, or {@code null}
 * @param userFullName linked user full name if resolved, or {@code null}
 * @param storeId linked store UUID if applicable, or {@code null}
 * @param storeName linked commercial store name if applicable, or {@code null}
 * @param reason requester reason or context
 * @param pendingObligationsAmount pending obligation snapshot at submission time
 * @param status current resolution status
 * @param supportChannel support contact channel instructions
 * @param slaHours committed SLA window in hours
 * @param resolutionNote administrative resolution note
 * @param createdAt Lima submission timestamp
 * @param resolvedAt Lima resolution timestamp if resolved
 * @param currency resolved obligation currency code ({@code PEN} or {@code USD})
 */
public record AdminAccountRequestResponse(
        UUID id,
        String trackingCode,
        AccountRequestType type,
        String identifier,
        UUID userId,
        String userFullName,
        UUID storeId,
        String storeName,
        String reason,
        BigDecimal pendingObligationsAmount,
        AccountRequestStatus status,
        String supportChannel,
        Integer slaHours,
        String resolutionNote,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        String currency) {

    /**
     * Backward-compatible constructor defaulting {@code currency} to {@code PEN}.
     *
     * @param id account request UUID
     * @param trackingCode public tracking code
     * @param type request category
     * @param identifier login identifier submitted with the request
     * @param userId linked user UUID
     * @param userFullName linked user full name
     * @param storeId linked store UUID
     * @param storeName linked commercial store name
     * @param reason requester reason or context
     * @param pendingObligationsAmount pending obligation snapshot
     * @param status current resolution status
     * @param supportChannel support contact channel instructions
     * @param slaHours committed SLA window in hours
     * @param resolutionNote administrative resolution note
     * @param createdAt Lima submission timestamp
     * @param resolvedAt Lima resolution timestamp
     */
    public AdminAccountRequestResponse(
            UUID id,
            String trackingCode,
            AccountRequestType type,
            String identifier,
            UUID userId,
            String userFullName,
            UUID storeId,
            String storeName,
            String reason,
            BigDecimal pendingObligationsAmount,
            AccountRequestStatus status,
            String supportChannel,
            Integer slaHours,
            String resolutionNote,
            LocalDateTime createdAt,
            LocalDateTime resolvedAt) {
        this(
                id,
                trackingCode,
                type,
                identifier,
                userId,
                userFullName,
                storeId,
                storeName,
                reason,
                pendingObligationsAmount,
                status,
                supportChannel,
                slaHours,
                resolutionNote,
                createdAt,
                resolvedAt,
                "PEN");
    }
}
