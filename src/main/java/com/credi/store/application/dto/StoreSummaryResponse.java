package com.credi.store.application.dto;

import com.credi.store.domain.model.StoreStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Store tenant summary DTO displayed in System Admin store management views.
 *
 * @param id store UUID
 * @param ruc 11-digit taxpayer identification number
 * @param businessName registered legal name
 * @param commercialName commercial display name
 * @param businessLine retail business category
 * @param address store street address
 * @param phone store contact phone
 * @param adminEmail primary store administrator login email
 * @param status affiliation status ({@code ACTIVA} or {@code INACTIVA})
 * @param deactivatedAt deactivation date or {@code null} when active
 * @param createdAt Lima creation timestamp
 */
public record StoreSummaryResponse(
        UUID id,
        String ruc,
        String businessName,
        String commercialName,
        String businessLine,
        String address,
        String phone,
        String adminEmail,
        StoreStatus status,
        LocalDate deactivatedAt,
        LocalDateTime createdAt) {
}
