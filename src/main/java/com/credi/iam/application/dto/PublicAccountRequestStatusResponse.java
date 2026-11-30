package com.credi.iam.application.dto;

import com.credi.iam.domain.model.AccountRequestStatus;
import com.credi.iam.domain.model.AccountRequestType;
import java.time.LocalDateTime;

/**
 * Non-enumerating public status response for an account recovery or closure request.
 *
 * @param trackingCode unique request tracking code ({@code SOL-2026-XXXX})
 * @param type request category
 * @param status current resolution status
 * @param supportChannel official Credi support contact channel
 * @param slaHours committed SLA window in hours
 * @param resolutionNote optional non-secret resolution note
 * @param createdAt Lima submission timestamp
 * @param resolvedAt Lima resolution timestamp if resolved
 */
public record PublicAccountRequestStatusResponse(
        String trackingCode,
        AccountRequestType type,
        AccountRequestStatus status,
        String supportChannel,
        Integer slaHours,
        String resolutionNote,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt) {
}
