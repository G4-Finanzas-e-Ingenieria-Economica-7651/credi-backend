package com.credi.iam.application.dto;

import com.credi.shared.domain.validation.InputValidation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
        @Size(max = 120, message = "El nombre completo no debe superar 120 caracteres.")
        @Pattern(regexp = InputValidation.PERSON_NAME_REGEX, message = InputValidation.PERSON_NAME_MESSAGE)
        String fullName,
        @NotBlank(message = "El teléfono es obligatorio.")
        @Size(max = 20, message = "El teléfono no debe superar 20 caracteres.")
        @Pattern(regexp = InputValidation.PERUVIAN_PHONE_REGEX, message = InputValidation.PERUVIAN_PHONE_MESSAGE)
        String phone,
        @NotBlank(message = "La dirección es obligatoria.")
        @Size(max = 200, message = "La dirección no debe superar 200 caracteres.")
        String address) {

    /**
     * Normalizes leading and trailing whitespace on string inputs before validation.
     */
    public UpdateAccountProfileRequest {
        fullName = InputValidation.trim(fullName);
        phone = InputValidation.trim(phone);
        address = InputValidation.trim(address);
    }
}
