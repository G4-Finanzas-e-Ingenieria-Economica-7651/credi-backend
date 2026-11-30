package com.credi.store.application.dto;

import com.credi.iam.application.dto.AdminUserSummaryResponse;

/**
 * Onboarding confirmation payload returning the created store, admin account, and one-time password.
 *
 * @param store newly created store summary
 * @param adminUser newly created store administrator user summary
 * @param temporaryPassword one-time plaintext temporary password
 */
public record CreateStoreResponse(
        StoreSummaryResponse store,
        AdminUserSummaryResponse adminUser,
        String temporaryPassword) {
}
