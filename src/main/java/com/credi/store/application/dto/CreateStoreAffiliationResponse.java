package com.credi.store.application.dto;

import com.credi.store.domain.model.AffiliationStatus;
import java.time.LocalDateTime;

/**
 * Confirmation payload returned after creating a public store affiliation request.
 *
 * @param trackingCode unique tracking code such as {@code AFI-2026-XXXX}
 * @param status initial affiliation workflow status
 * @param demoVerificationCode 6-digit verification code displayed in the academic demo environment
 * @param message guidance message for completing step 2 verification
 * @param slaHours committed review SLA window in hours
 * @param createdAt Lima creation timestamp
 */
public record CreateStoreAffiliationResponse(
        String trackingCode,
        AffiliationStatus status,
        String demoVerificationCode,
        String message,
        int slaHours,
        LocalDateTime createdAt) {
}
