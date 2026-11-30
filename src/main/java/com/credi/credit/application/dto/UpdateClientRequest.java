package com.credi.credit.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
        @NotBlank(message = "Los nombres son obligatorios.") @Size(max = 100) String firstName,
        @NotBlank(message = "Los apellidos son obligatorios.") @Size(max = 120) String lastName,
        @NotBlank(message = "El celular o WhatsApp es obligatorio.") @Size(max = 20) String phone,
        @Size(max = 250) String address,
        @NotNull(message = "Las condiciones crediticias son obligatorias.")
        @Valid
        CreditConditionInputDto creditCondition) {
}
