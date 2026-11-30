package com.credi.credit.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Request payload for simulating a French-method installment schedule.
 *
 * @param clientId optional store customer UUID whose active credit conditions are simulated
 * @param amount principal purchase amount to finance
 * @param installments requested number of monthly installments
 * @param purchaseDateTime optional ISO date-time overriding the current clock timestamp
 * @param overrideRate optional compensatory rate override used before saving a client
 * @param cutoffDay optional monthly cut-off day override (1..28)
 * @param cutoffTime optional cut-off time override
 * @param paymentDay optional monthly payment day override (1..30)
 * @param applyGracePeriod optional flag to capitalize total grace days before installment 1 (defaults to {@code true})
 */
public record InstallmentSimulationRequest(
        UUID clientId,
        @NotNull(message = "El monto a simular es obligatorio.")
        @DecimalMin(value = "0.01", message = "El monto debe ser mayor a 0.00.")
        BigDecimal amount,
        @Min(value = 1, message = "El número de cuotas debe ser al menos 1.") int installments,
        String purchaseDateTime,
        @Valid OverrideRateInputDto overrideRate,
        @Min(1) @Max(28) Integer cutoffDay,
        LocalTime cutoffTime,
        @Min(1) @Max(30) Integer paymentDay,
        Boolean applyGracePeriod) {

    /**
     * Constructs a simulation request with total grace capitalization enabled by default.
     *
     * @param clientId optional store customer UUID whose active credit conditions are simulated
     * @param amount principal purchase amount to finance
     * @param installments requested number of monthly installments
     * @param purchaseDateTime optional ISO date-time overriding the current clock timestamp
     * @param overrideRate optional compensatory rate override used before saving a client
     * @param cutoffDay optional monthly cut-off day override (1..28)
     * @param cutoffTime optional cut-off time override
     * @param paymentDay optional monthly payment day override (1..30)
     */
    public InstallmentSimulationRequest(
            UUID clientId,
            BigDecimal amount,
            int installments,
            String purchaseDateTime,
            OverrideRateInputDto overrideRate,
            Integer cutoffDay,
            LocalTime cutoffTime,
            Integer paymentDay) {
        this(
                clientId,
                amount,
                installments,
                purchaseDateTime,
                overrideRate,
                cutoffDay,
                cutoffTime,
                paymentDay,
                Boolean.TRUE);
    }
}
