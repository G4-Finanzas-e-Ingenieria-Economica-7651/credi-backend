package com.credi.store.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Administrative rejection payload specifying why a store affiliation request was declined.
 *
 * @param reason administrative rejection explanation
 */
public record RejectAffiliationRequest(
        @NotBlank(message = "El motivo de rechazo es obligatorio.")
        @Size(max = 500, message = "El motivo no debe superar 500 caracteres.")
        String reason) {
}
