package com.credi.credit.application.dto;

import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * Compensatory interest rate override payload used when simulating schedules before saving a client.
 *
 * @param tipo rate classification ({@code EFECTIVA} or {@code NOMINAL})
 * @param periodo reference time horizon of the rate
 * @param tasa decimal rate value (e.g. {@code 0.185} for 18.50%)
 * @param capitalizacionDias compounding interval in days when {@code tipo == NOMINAL}
 */
public record OverrideRateInputDto(
        @NotNull(message = "El tipo de tasa es obligatorio.") RateType tipo,
        @NotNull(message = "El periodo de tasa es obligatorio.") RatePeriod periodo,
        @NotNull(message = "El valor de la tasa es obligatorio.")
        @DecimalMin(value = "0.0", message = "La tasa no puede ser negativa.")
        BigDecimal tasa,
        Integer capitalizacionDias) {
}
