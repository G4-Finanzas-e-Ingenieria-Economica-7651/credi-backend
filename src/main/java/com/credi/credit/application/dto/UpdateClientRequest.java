package com.credi.credit.application.dto;

import com.credi.shared.domain.validation.InputValidation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to update a customer's profile and version their active credit condition.
 *
 * @param firstName updated given names
 * @param lastName updated family names
 * @param phone updated contact phone number
 * @param address optional updated residential address
 * @param creditCondition updated credit line, cycle, and interest rate contract
 */
public record UpdateClientRequest(
        @NotBlank(message = "Los nombres son obligatorios.")
        @Size(max = 100)
        @Pattern(
                regexp = InputValidation.PERSON_NAME_REGEX,
                message = "Los nombres solo pueden contener letras, espacios, puntos, guiones o apóstrofos.")
        String firstName,
        @NotBlank(message = "Los apellidos son obligatorios.")
        @Size(max = 120)
        @Pattern(
                regexp = InputValidation.PERSON_NAME_REGEX,
                message = "Los apellidos solo pueden contener letras, espacios, puntos, guiones o apóstrofos.")
        String lastName,
        @NotBlank(message = "El celular o WhatsApp es obligatorio.")
        @Size(max = 20)
        @Pattern(regexp = InputValidation.PERUVIAN_PHONE_REGEX, message = InputValidation.PERUVIAN_PHONE_MESSAGE)
        String phone,
        @Size(max = 250) String address,
        @NotNull(message = "Las condiciones crediticias son obligatorias.")
        @Valid
        CreditConditionInputDto creditCondition) {

    /**
     * Normalizes leading and trailing whitespace on string inputs before validation.
     */
    public UpdateClientRequest {
        firstName = InputValidation.trim(firstName);
        lastName = InputValidation.trim(lastName);
        phone = InputValidation.trim(phone);
        address = InputValidation.trim(address);
    }
}
