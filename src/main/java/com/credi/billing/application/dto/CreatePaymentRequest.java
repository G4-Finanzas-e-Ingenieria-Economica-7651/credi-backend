package com.credi.billing.application.dto;

import com.credi.billing.domain.model.PaymentMethod;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Request payload to settle an unpaid billing cut-off statement at the store cash desk.
 *
 * @param cutOffId target unpaid cut-off statement UUID
 * @param amountReceived total amount tendered by the customer
 * @param paymentMethod payment tender method ({@code EFECTIVO}, {@code YAPE_PLIN}, or {@code POS})
 * @param operationNumber electronic voucher or operation number required for Yape/Plin and POS
 * @param paymentDate optional effective collection date overriding the application clock date
 */
public record CreatePaymentRequest(
        @JsonAlias("cutoffId")
        @NotNull(message = "El identificador de la lista de pago es obligatorio.")
        UUID cutOffId,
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
     * @param cutOffId target unpaid cut-off statement UUID
     * @param amountReceived total amount tendered by the customer
     * @param paymentMethod payment tender method
     * @param operationNumber electronic voucher or operation number
     */
    public CreatePaymentRequest(
            UUID cutOffId,
            BigDecimal amountReceived,
            PaymentMethod paymentMethod,
            String operationNumber) {
        this(cutOffId, amountReceived, paymentMethod, operationNumber, null);
    }
}
