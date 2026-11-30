package com.credi.store.application.dto;

import com.credi.store.domain.model.StoreStatus;
import jakarta.validation.constraints.NotNull;

/**
 * Request payload to update a store tenant's operational status.
 *
 * @param status target store status ({@code ACTIVA} or {@code INACTIVA})
 */
public record UpdateStoreStatusRequest(
        @NotNull(message = "El estado de la tienda es obligatorio.") StoreStatus status) {
}
