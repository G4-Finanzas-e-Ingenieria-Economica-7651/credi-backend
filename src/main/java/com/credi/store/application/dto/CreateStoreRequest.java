package com.credi.store.application.dto;

import com.credi.shared.domain.validation.InputValidation;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to onboard a new affiliated store tenant and its primary administrator.
 *
 * @param ruc unique 11-digit Peruvian RUC
 * @param businessName legal business name (falls back to {@code commercialName} if blank)
 * @param commercialName commercial store name (falls back to {@code businessName} if blank)
 * @param businessLine retail business line category
 * @param address physical store street address
 * @param phone store contact phone number
 * @param adminEmail email address assigned as the store administrator's login
 * @param adminFullName optional full display name for the store administrator
 */
public record CreateStoreRequest(
        @NotBlank(message = "El RUC es obligatorio.")
        @Pattern(regexp = "^[0-9]{11}$", message = "El RUC debe tener exactamente 11 dígitos numéricos.")
        String ruc,
        @Size(max = 150) String businessName,
        @Size(max = 120) String commercialName,
        @NotBlank(message = "El giro comercial es obligatorio.") @Size(max = 80) String businessLine,
        @NotBlank(message = "La dirección es obligatoria.") @Size(max = 200) String address,
        @NotBlank(message = "El teléfono es obligatorio.")
        @Size(max = 20)
        @Pattern(regexp = InputValidation.PERUVIAN_PHONE_REGEX, message = InputValidation.PERUVIAN_PHONE_MESSAGE)
        String phone,
        @NotBlank(message = "El correo del administrador es obligatorio.")
        @Email(message = "Ingresa un correo electrónico válido.")
        @Size(max = 254)
        String adminEmail,
        @Size(max = 120)
        @Pattern(regexp = InputValidation.PERSON_NAME_REGEX, message = InputValidation.PERSON_NAME_MESSAGE)
        String adminFullName) {

    /**
     * Normalizes leading and trailing whitespace on string inputs before validation.
     */
    public CreateStoreRequest {
        ruc = InputValidation.trim(ruc);
        businessName = InputValidation.trim(businessName);
        commercialName = InputValidation.trim(commercialName);
        businessLine = InputValidation.trim(businessLine);
        address = InputValidation.trim(address);
        phone = InputValidation.trim(phone);
        adminEmail = InputValidation.trim(adminEmail);
        adminFullName = InputValidation.trimToNull(adminFullName);
    }
}
