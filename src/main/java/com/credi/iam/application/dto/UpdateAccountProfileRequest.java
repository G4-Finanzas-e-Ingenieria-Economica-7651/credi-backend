package com.credi.iam.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Self-service profile update payload for editing contact information.
 *
 * @param fullName updated display full name
 * @param phone updated contact phone number
 * @param address updated street address
 */
public record UpdateAccountProfileRequest(
        @NotBlank(message = "El nombre completo es obligatorio.")
        @Size(max = 150, message = "El nombre completo no debe superar 150 caracteres.")
        String fullName,
        @NotBlank(message = "El teléfono es obligatorio.")
        @Size(max = 20, message = "El teléfono no debe superar 20 caracteres.")
        String phone,
        @NotBlank(message = "La dirección es obligatoria.")
        @Size(max = 200, message = "La dirección no debe superar 200 caracteres.")
        String address) {
}
