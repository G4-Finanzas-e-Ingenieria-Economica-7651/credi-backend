package com.credi.iam.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for {@code POST /api/auth/recover-request}.
 *
 * @param identifier account username or email requesting recovery assistance
 * @param profile optional selected profile tab
 */
public record RecoverPasswordRequest(
        @NotBlank(message = "El usuario o correo es obligatorio.") @Size(max = 254) String identifier,
        String profile) {
}
