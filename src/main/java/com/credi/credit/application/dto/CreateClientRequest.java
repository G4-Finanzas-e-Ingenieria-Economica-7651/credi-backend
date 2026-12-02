package com.credi.credit.application.dto;

import com.credi.credit.domain.model.DocumentType;
import com.credi.shared.domain.validation.InputValidation;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
        @NotBlank(message = "El usuario del cliente es obligatorio.")
        @Size(min = 3, max = 120, message = InputValidation.USERNAME_MESSAGE)
        @Pattern(regexp = InputValidation.USERNAME_REGEX, message = InputValidation.USERNAME_MESSAGE)
        String username,
        @NotNull(message = "Las condiciones crediticias son obligatorias.")
        @Valid
        CreditConditionInputDto creditCondition) {

    /**
     * Normalizes leading and trailing whitespace on string inputs before validation.
     */
    public CreateClientRequest {
        documentNumber = InputValidation.trim(documentNumber);
        firstName = InputValidation.trim(firstName);
        lastName = InputValidation.trim(lastName);
        phone = InputValidation.trim(phone);
        address = InputValidation.trim(address);
        username = InputValidation.trim(username);
    }

    /**
     * Validates that {@code documentNumber} matches the format required for {@code documentType}.
     *
     * @return {@code true} when blank/null (handled by field constraints) or matching the document type regex
     */
    @JsonIgnore
    @AssertTrue(
            message = "El número de documento no es válido "
                    + "(DNI: 8 dígitos; CE: 9 a 12 alfanuméricos; OTRO: 6 a 20 alfanuméricos o guiones).")
    public boolean isDocumentNumberValidForType() {
        if (documentType == null || documentNumber == null || documentNumber.isBlank()) {
            return true;
        }
        return switch (documentType) {
            case DNI -> InputValidation.DNI_PATTERN.matcher(documentNumber).matches();
            case CE -> InputValidation.CE_PATTERN.matcher(documentNumber).matches();
            case OTRO -> InputValidation.OTHER_DOC_PATTERN.matcher(documentNumber).matches();
        };
    }
}
