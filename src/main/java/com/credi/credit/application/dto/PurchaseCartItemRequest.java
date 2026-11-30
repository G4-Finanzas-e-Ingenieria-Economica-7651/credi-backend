package com.credi.credit.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Cart line item submitted when registering a credit sale at point of sale.
 *
 * @param productId catalog product or service UUID
 * @param quantity purchased quantity (up to 3 decimal places)
 */
public record PurchaseCartItemRequest(
        @NotNull(message = "El producto es obligatorio.") UUID productId,
        @NotNull(message = "La cantidad es obligatoria.")
        @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor a 0.")
        @Digits(integer = 9, fraction = 3, message = "La cantidad admite como máximo 3 decimales.")
        BigDecimal quantity) {
}
