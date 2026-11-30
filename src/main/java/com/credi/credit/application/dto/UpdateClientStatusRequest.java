package com.credi.credit.application.dto;

import com.credi.credit.domain.model.ClientStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload to change a customer's credit operational status.
 *
 * @param status target customer credit status ({@code ACTIVO}, {@code BLOQUEADO}, or {@code INACTIVO})
 */
public record UpdateClientStatusRequest(
        @NotNull(message = "El estado del cliente es obligatorio.") ClientStatus status) {
}
