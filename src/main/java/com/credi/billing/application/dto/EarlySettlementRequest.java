package com.credi.billing.application.dto;

import com.credi.billing.domain.model.PaymentMethod;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Request payload to settle an unbilled single-payment purchase or upcoming cut-off statement early.
 *
 * @param targetType obligation target discriminator ({@code COMPRA} or {@code CORTE})
 * @param targetId target purchase or cut-off UUID
 * @param amountReceived total amount tendered by the customer
 * @param paymentMethod payment tender method ({@code EFECTIVO}, {@code YAPE_PLIN}, or {@code POS})
 * @param operationNumber electronic voucher or operation number required for Yape/Plin and POS
 * @param paymentDate optional evaluation/settlement date overriding the application clock date
 */
public record EarlySettlementRequest(
        @NotNull(message = "El tipo de obligación es obligatorio.")
        EarlySettlementTargetType targetType,
        @NotNull(message = "El identificador de la obligación es obligatorio.")
        UUID targetId,
        @JsonAlias("amount")
        @NotNull(message = "El monto recibido es obligatorio.")
        BigDecimal amountReceived,
        @NotNull(message = "El medio de pago es obligatorio.")
        PaymentMethod paymentMethod,
        String operationNumber,
        LocalDate paymentDate) {

    /**
     * Backward-compatible constructor defaulting {@code paymentDate} to {@code null}.
     *
     * @param targetType obligation target discriminator
     * @param targetId target purchase or cut-off UUID
     * @param amountReceived total amount tendered
     * @param paymentMethod tender method
     * @param operationNumber optional electronic operation reference
     */
    public EarlySettlementRequest(
            EarlySettlementTargetType targetType,
            UUID targetId,
            BigDecimal amountReceived,
            PaymentMethod paymentMethod,
            String operationNumber) {
        this(targetType, targetId, amountReceived, paymentMethod, operationNumber, null);
    }
}
