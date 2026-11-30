package com.credi.store.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request payload carrying the 6-digit contact verification code for a store affiliation request.
 *
 * @param code 6-digit verification code
 */
public record VerifyAffiliationRequest(
        @NotBlank(message = "El código de verificación es obligatorio.")
        @Pattern(regexp = "^[0-9]{6}$", message = "El código de verificación debe tener 6 dígitos.")
        String code) {
}
