package com.credi.store.application.dto;

import com.credi.store.domain.model.AffiliationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Public and administrative status view of a store affiliation onboarding request.
 *
 * @param id affiliation request UUID
 * @param trackingCode unique tracking code ({@code AFI-2026-XXXXXXXX})
 * @param commercialName store commercial display name
 * @param legalName store legal registered name
 * @param ruc 11-digit RUC
 * @param category retail category
 * @param address physical store street address
 * @param phone store contact phone number
 * @param ownerFullName store owner's full name
 * @param ownerEmail store owner's contact email
 * @param status current affiliation workflow state
 * @param verified whether the 6-digit confirmation code was verified
 * @param resolutionNote optional resolution note or rejection reason
 * @param slaHours committed review SLA window in hours
 * @param createdAt Lima submission timestamp
 * @param resolvedAt Lima resolution timestamp if resolved
 * @param storeId created store UUID when approved, or {@code null}
 * @param demoVerificationCode rotated 6-digit demo OTP returned only on resend
 * @param message optional informational status guidance message
 */
public record StoreAffiliationStatusResponse(
        UUID id,
        String trackingCode,
        String commercialName,
        String legalName,
        String ruc,
        String category,
        String address,
        String phone,
        String ownerFullName,
        String ownerEmail,
        AffiliationStatus status,
        boolean verified,
        String resolutionNote,
        int slaHours,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        UUID storeId,
        @JsonInclude(JsonInclude.Include.NON_NULL) String demoVerificationCode,
        @JsonInclude(JsonInclude.Include.NON_NULL) String message) {

    /**
     * Backward-compatible constructor omitting resend-only fields.
     *
     * @param id affiliation request UUID
     * @param trackingCode unique tracking code
     * @param commercialName store commercial display name
     * @param legalName store legal registered name
     * @param ruc 11-digit RUC
     * @param category retail category
     * @param address physical store street address
     * @param phone store contact phone number
     * @param ownerFullName store owner's full name
     * @param ownerEmail store owner's contact email
     * @param status current affiliation workflow state
     * @param verified whether the 6-digit confirmation code was verified
     * @param resolutionNote optional resolution note or rejection reason
     * @param slaHours committed review SLA window in hours
     * @param createdAt Lima submission timestamp
     * @param resolvedAt Lima resolution timestamp if resolved
     * @param storeId created store UUID when approved, or {@code null}
     */
    public StoreAffiliationStatusResponse(
            UUID id,
            String trackingCode,
            String commercialName,
            String legalName,
            String ruc,
            String category,
            String address,
            String phone,
            String ownerFullName,
            String ownerEmail,
            AffiliationStatus status,
            boolean verified,
            String resolutionNote,
            int slaHours,
            LocalDateTime createdAt,
            LocalDateTime resolvedAt,
            UUID storeId) {
        this(
                id,
                trackingCode,
                commercialName,
                legalName,
                ruc,
                category,
                address,
                phone,
                ownerFullName,
                ownerEmail,
                status,
                verified,
                resolutionNote,
                slaHours,
                createdAt,
                resolvedAt,
                storeId,
                null,
                null);
    }
}
