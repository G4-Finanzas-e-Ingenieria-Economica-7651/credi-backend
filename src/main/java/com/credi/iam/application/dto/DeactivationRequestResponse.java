package com.credi.iam.application.dto;

import com.credi.iam.domain.model.AccountRequestStatus;

/**
 * Confirmation payload returned after registering an eligible account closure request.
 *
 * @param trackingCode unique tracking code such as {@code SOL-2026-XXXX}
 * @param status initial request status ({@code PENDIENTE})
 * @param slaHours committed resolution SLA window in hours
 * @param message confirmation message for the user
 */
public record DeactivationRequestResponse(
        String trackingCode,
        AccountRequestStatus status,
        Integer slaHours,
        String message) {
}
