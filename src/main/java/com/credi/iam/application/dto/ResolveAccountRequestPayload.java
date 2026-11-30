package com.credi.iam.application.dto;

import com.credi.iam.domain.model.AccountRequestStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Administrative decision payload for resolving a pending account request.
 *
 * @param status target resolution status ({@code ATENDIDA} or {@code RECHAZADA})
 * @param resolutionNote optional resolution note explaining the decision
 */
public record ResolveAccountRequestPayload(
        @NotNull(message = "El estado de resolución es obligatorio.")
        AccountRequestStatus status,
        @Size(max = 500, message = "La nota de resolución no debe superar 500 caracteres.")
        String resolutionNote) {
}
