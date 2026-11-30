package com.credi.credit.application.dto;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * Input payload defining or overriding credit conditions for customer onboarding, updates, or simulations.
 *
 * @param currency credit currency
 * @param creditLimit credit limit amount
 * @param maxInstallments maximum allowed installments (1..12)
 * @param cutoffDay monthly cut-off day between 1 and 28
 * @param cutoffTime daily cut-off time
 * @param paymentDay monthly payment day between 1 and 30
 * @param compRateType compensatory rate type
 * @param compRatePeriod compensatory rate reference period
 * @param compRateDecimal compensatory rate decimal value
 * @param compCapDays optional nominal compounding interval in days
 * @param moraRateType optional moratory rate type
 * @param moraRatePeriod optional moratory rate period
 * @param moraRateDecimal optional moratory rate decimal value
 * @param moraCapDays optional nominal moratory compounding interval in days
 * @param acceptsLaw27291 electronic consent under Peruvian Law 27291
 */
public record CreditConditionInputDto(
        @NotNull(message = "La moneda es obligatoria.") CurrencyCode currency,
        @NotNull(message = "La línea de crédito es obligatoria.")
        @DecimalMin(value = "0.01", message = "La línea de crédito debe ser mayor a 0.00.")
        BigDecimal creditLimit,
        @Min(value = 1, message = "El plazo máximo debe ser al menos 1 mes.")
        @Max(value = 12, message = "El plazo máximo no debe exceder 12 meses.")
        int maxInstallments,
        @Min(value = 1, message = "El día de corte debe estar entre 1 y 28.")
        @Max(value = 28, message = "El día de corte debe estar entre 1 y 28.")
        int cutoffDay,
        @NotNull(message = "La hora de corte es obligatoria.") LocalTime cutoffTime,
        @Min(value = 1, message = "El día de pago debe estar entre 1 y 30.")
        @Max(value = 30, message = "El día de pago debe estar entre 1 y 30.")
        int paymentDay,
        @NotNull(message = "El tipo de tasa compensatoria es obligatorio.") RateType compRateType,
        @NotNull(message = "El periodo de tasa compensatoria es obligatorio.") RatePeriod compRatePeriod,
        @NotNull(message = "La tasa compensatoria es obligatoria.")
        @DecimalMin(value = "0.0", message = "La tasa compensatoria no puede ser negativa.")
        BigDecimal compRateDecimal,
        Integer compCapDays,
        RateType moraRateType,
        RatePeriod moraRatePeriod,
        @DecimalMin(value = "0.0", message = "La tasa moratoria no puede ser negativa.") BigDecimal moraRateDecimal,
        Integer moraCapDays,
        Boolean acceptsLaw27291) {
}
