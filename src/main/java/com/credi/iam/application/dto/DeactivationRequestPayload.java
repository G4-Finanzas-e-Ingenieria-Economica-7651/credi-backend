package com.credi.iam.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Authenticated request payload to submit an account closure request.
 *
 * @param reason requester explanation for requesting account deactivation
 */
public record DeactivationRequestPayload(
        @NotBlank(message = "El motivo de baja es obligatorio.")
        @Size(max = 500, message = "El motivo no debe superar 500 caracteres.")
        String reason) {
}
