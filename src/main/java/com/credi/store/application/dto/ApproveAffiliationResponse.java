package com.credi.store.application.dto;

import com.credi.store.domain.model.AffiliationStatus;
import java.util.UUID;

/**
 * Administrative approval result containing the newly provisioned store and initial credentials.
 *
 * @param affiliationId approved affiliation request UUID
 * @param trackingCode affiliation tracking code
 * @param storeId newly created store UUID
 * @param storeName commercial name of the created store
 * @param adminEmail email login assigned to the store administrator
 * @param temporaryPassword one-time temporary password for initial login
 * @param status resulting affiliation status ({@code APROBADA})
 */
public record ApproveAffiliationResponse(
        UUID affiliationId,
        String trackingCode,
        UUID storeId,
        String storeName,
        String adminEmail,
        String temporaryPassword,
        AffiliationStatus status) {
}
