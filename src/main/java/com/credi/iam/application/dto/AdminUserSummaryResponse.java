package com.credi.iam.application.dto;

import com.credi.iam.domain.model.UserStatus;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Platform user summary DTO displayed on System Admin user management screens.
 *
 * @param id user UUID
 * @param role normalized role code
 * @param storeId affiliated store UUID or {@code null}
 * @param storeName affiliated store commercial name or {@code null}
 * @param email login username or email
 * @param fullName full display name
 * @param status operational account status
 * @param createdAt Lima creation timestamp
 */
public record AdminUserSummaryResponse(
        UUID id,
        String role,
        UUID storeId,
        String storeName,
        String email,
        String fullName,
        UserStatus status,
        LocalDateTime createdAt) {
}
