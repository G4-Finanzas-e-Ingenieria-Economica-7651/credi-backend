package com.credi.iam.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Authenticated self-service account profile, obligations summary, and Ley N. 29733 data notice.
 *
 * @param userId authenticated user UUID
 * @param role assigned RBAC role name
 * @param identifier login identifier or email address
 * @param fullName user display full name
 * @param email contact email or portal identifier
 * @param phone contact phone number when bound to customer or store profile
 * @param address physical address when bound to customer or store profile
 * @param storeName affiliated store commercial name when applicable
 * @param documentNumber customer DNI/CE or store RUC when applicable
 * @param pendingObligationsAmount total active credit obligations rounded to 2 decimals
 * @param currency active currency code ({@code PEN} or {@code USD})
 * @param canRequestClosure whether account closure can currently be requested
 * @param blockingReason explanation when closure is blocked, or {@code null}
 * @param activeClosureTrackingCode existing pending closure tracking code, or {@code null}
 * @param dataRetentionNotice personal data rights and accounting retention notice
 */
public record AccountProfileResponse(
        UUID userId,
        String role,
        String identifier,
        String fullName,
        String email,
        String phone,
        String address,
        String storeName,
        String documentNumber,
        BigDecimal pendingObligationsAmount,
        String currency,
        boolean canRequestClosure,
        String blockingReason,
        String activeClosureTrackingCode,
        String dataRetentionNotice) {
}
