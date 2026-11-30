package com.credi.credit.application.dto;

import com.credi.credit.domain.model.DocumentType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload to onboard a new credit customer with portal credentials and Law 27291 consent.
 *
 * @param documentType identity document classification
 * @param documentNumber document number unique within the store
 * @param firstName customer given names
 * @param lastName customer family names
 * @param phone contact or WhatsApp mobile number
 * @param address optional residential address
 * @param username portal login identifier assigned to the customer
 * @param creditCondition initial contracted credit line, cycle, and interest rate terms
 */
public record CreateClientRequest(
        @NotNull(message = "El tipo de documento es obligatorio.") DocumentType documentType,
        @NotBlank(message = "El número de documento es obligatorio.") @Size(max = 20) String documentNumber,
        @NotBlank(message = "Los nombres son obligatorios.") @Size(max = 100) String firstName,
        @NotBlank(message = "Los apellidos son obligatorios.") @Size(max = 120) String lastName,
        @NotBlank(message = "El celular o WhatsApp es obligatorio.") @Size(max = 20) String phone,
        @Size(max = 250) String address,
        @NotBlank(message = "El usuario del cliente es obligatorio.") @Size(max = 254) String username,
        @NotNull(message = "Las condiciones crediticias son obligatorias.")
        @Valid
        CreditConditionInputDto creditCondition) {
}
