package com.credi.credit.application.dto;

import com.credi.credit.domain.model.PurchaseModality;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * Point-of-sale request payload to originate a commercial credit purchase.
 *
 * @param clientId purchasing customer UUID
 * @param modality selected repayment modality ({@code PAGO_UNICO} or {@code CUOTAS})
 * @param installments requested installment count (ignored/1 for {@code PAGO_UNICO}, 2..N for {@code CUOTAS})
 * @param purchaseDateTime optional ISO timestamp overriding the deterministic clock when permitted
 * @param items non-empty list of cart items
 * @param applyGracePeriod optional flag to capitalize total grace days before installment 1 (defaults to {@code true})
 * @param offlineSync optional flag indicating an offline-queued purchase synced later (defaults to {@code false})
 */
public record CreatePurchaseRequest(
        @NotNull(message = "El cliente es obligatorio.") UUID clientId,
        @NotNull(message = "La modalidad es obligatoria.") PurchaseModality modality,
        @Min(value = 1, message = "El número de cuotas debe ser al menos 1.") int installments,
        String purchaseDateTime,
        @NotEmpty(message = "Debe incluir al menos un producto en el carrito.")
        @Valid
        List<PurchaseCartItemRequest> items,
        Boolean applyGracePeriod,
        Boolean offlineSync) {

    /**
     * Constructs a purchase request with total grace capitalization enabled and online mode by default.
     *
     * @param clientId purchasing customer UUID
     * @param modality selected repayment modality ({@code PAGO_UNICO} or {@code CUOTAS})
     * @param installments requested installment count (ignored/1 for {@code PAGO_UNICO}, 2..N for {@code CUOTAS})
     * @param purchaseDateTime optional ISO timestamp overriding the deterministic clock when permitted
     * @param items non-empty list of cart items
     */
    public CreatePurchaseRequest(
            UUID clientId,
            PurchaseModality modality,
            int installments,
            String purchaseDateTime,
            List<PurchaseCartItemRequest> items) {
        this(clientId, modality, installments, purchaseDateTime, items, Boolean.TRUE, Boolean.FALSE);
    }

    /**
     * Constructs an online purchase request with explicit grace-period toggle.
     *
     * @param clientId purchasing customer UUID
     * @param modality selected repayment modality ({@code PAGO_UNICO} or {@code CUOTAS})
     * @param installments requested installment count (ignored/1 for {@code PAGO_UNICO}, 2..N for {@code CUOTAS})
     * @param purchaseDateTime optional ISO timestamp overriding the deterministic clock when permitted
     * @param items non-empty list of cart items
     * @param applyGracePeriod optional flag to capitalize total grace days before installment 1
     */
    public CreatePurchaseRequest(
            UUID clientId,
            PurchaseModality modality,
            int installments,
            String purchaseDateTime,
            List<PurchaseCartItemRequest> items,
            Boolean applyGracePeriod) {
        this(clientId, modality, installments, purchaseDateTime, items, applyGracePeriod, Boolean.FALSE);
    }
}
