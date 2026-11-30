package com.credi.iam.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request payload for {@code POST /api/auth/change-password}.
 *
 * @param currentPassword user's existing plaintext password for verification
 * @param newPassword new strong password satisfying length, uppercase, digit, and symbol policy
 */
public record ChangePasswordRequest(
        @NotBlank(message = "La contraseña actual es obligatoria.")
        String currentPassword,
        @NotBlank(message = "La nueva contraseña es obligatoria.")
        @Pattern(
                regexp = "^(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,128}$",
                message = "La nueva contraseña debe tener al menos 8 caracteres, "
                        + "una mayúscula, un número y un símbolo.")
        String newPassword) {
}
