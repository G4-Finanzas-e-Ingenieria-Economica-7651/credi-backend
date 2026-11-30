package com.credi.credit.application.dto;

/**
 * Response returned when activating credit for a new customer, including their one-time portal password.
 *
 * @param client created customer credit profile
 * @param temporaryPassword generated policy-compliant temporary password
 */
public record CreateClientResponse(
        ClientDetailResponse client,
        String temporaryPassword) {
}
