package com.credi.iam.application.dto;

/**
 * Response returned when resetting a user's password to a generated temporary value.
 *
 * @param temporaryPassword one-time plaintext temporary password shown to the administrator
 */
public record ResetPasswordResponse(String temporaryPassword) {
}
