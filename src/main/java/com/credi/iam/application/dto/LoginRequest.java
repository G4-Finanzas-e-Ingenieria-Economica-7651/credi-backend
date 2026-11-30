package com.credi.iam.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload submitted to {@code POST /api/auth/login}.
 *
 * @param profile target login profile ({@code TIENDA}, {@code ADMIN_NEGOCIO}, {@code CLIENTE},
 *                {@code ADMIN}, or {@code ADMIN_SISTEMA})
 * @param identifier login email address or username
 * @param password plaintext secret to verify against BCrypt hash
 * @param rememberMe optional flag extending JWT token lifetime when true
 */
public record LoginRequest(
        @NotBlank(message = "El perfil es obligatorio.") String profile,
        @NotBlank(message = "El usuario o correo es obligatorio.") @Size(max = 254) String identifier,
        @NotBlank(message = "La contraseña es obligatoria.") String password,
        Boolean rememberMe) {
}
