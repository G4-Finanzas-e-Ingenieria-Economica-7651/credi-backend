package com.credi.iam.application.dto;

import com.credi.iam.domain.model.UserStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload to update a user's operational status.
 *
 * @param status target account status ({@code ACTIVO}, {@code BLOQUEADO}, or {@code INACTIVO})
 */
public record UpdateUserStatusRequest(
        @NotNull(message = "El estado de usuario es obligatorio.") UserStatus status) {
}
