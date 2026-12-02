package com.credi.store.application.dto;

import com.credi.shared.domain.validation.InputValidation;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Public request payload submitted by a prospective store owner to apply for Credi affiliation.
 *
 * @param ruc 11-digit Peruvian RUC
 * @param legalName registered corporate or legal name
 * @param commercialName commercial display name shown to customers
 * @param category retail business line category
 * @param address physical store street address
 * @param phone store contact phone number
 * @param ownerFullName store owner's full name
 * @param ownerDni store owner's 8-digit Peruvian DNI
 * @param ownerEmail store owner's contact email address
 */
public record CreateStoreAffiliationRequest(
        @NotBlank(message = "El RUC es obligatorio.")
        @Pattern(regexp = "^[0-9]{11}$", message = "El RUC debe tener exactamente 11 dígitos numéricos.")
        String ruc,
        @NotBlank(message = "La razón social es obligatoria.")
        @Size(max = 150, message = "La razón social no debe superar 150 caracteres.")
        String legalName,
        @NotBlank(message = "El nombre comercial es obligatorio.")
        @Size(max = 120, message = "El nombre comercial no debe superar 120 caracteres.")
        String commercialName,
        @NotBlank(message = "El rubro comercial es obligatorio.")
        @Size(max = 80, message = "El rubro no debe superar 80 caracteres.")
        String category,
        @NotBlank(message = "La dirección es obligatoria.")
        @Size(max = 200, message = "La dirección no debe superar 200 caracteres.")
        String address,
        @NotBlank(message = "El teléfono es obligatorio.")
        @Size(max = 20, message = "El teléfono no debe superar 20 caracteres.")
        @Pattern(regexp = InputValidation.PERUVIAN_PHONE_REGEX, message = InputValidation.PERUVIAN_PHONE_MESSAGE)
        String phone,
        @NotBlank(message = "El nombre completo del titular es obligatorio.")
        @Size(max = 120, message = "El nombre del titular no debe superar 120 caracteres.")
        @Pattern(regexp = InputValidation.PERSON_NAME_REGEX, message = InputValidation.PERSON_NAME_MESSAGE)
        String ownerFullName,
        @NotBlank(message = "El DNI del titular es obligatorio.")
        @Pattern(regexp = "^[0-9]{8}$", message = "El DNI debe tener exactamente 8 dígitos numéricos.")
        String ownerDni,
        @NotBlank(message = "El correo del titular es obligatorio.")
        @Email(message = "Ingresa un correo electrónico válido.")
        @Size(max = 150, message = "El correo no debe superar 150 caracteres.")
        String ownerEmail) {

    /**
     * Normalizes leading and trailing whitespace on string inputs before validation.
     */
    public CreateStoreAffiliationRequest {
        ruc = InputValidation.trim(ruc);
        legalName = InputValidation.trim(legalName);
        commercialName = InputValidation.trim(commercialName);
        category = InputValidation.trim(category);
        address = InputValidation.trim(address);
        phone = InputValidation.trim(phone);
        ownerFullName = InputValidation.trim(ownerFullName);
        ownerDni = InputValidation.trim(ownerDni);
        ownerEmail = InputValidation.trim(ownerEmail);
    }
}
