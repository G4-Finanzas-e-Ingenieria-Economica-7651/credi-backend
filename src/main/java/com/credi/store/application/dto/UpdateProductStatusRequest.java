package com.credi.store.application.dto;

import com.credi.store.domain.model.ProductStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload to update a catalog product status ({@code ACTIVO}, {@code AGOTADO}, or {@code BAJA}).
 *
 * @param status target product status
 */
public record UpdateProductStatusRequest(
        @NotNull(message = "El estado del producto es obligatorio.") ProductStatus status) {
}
