package com.credi.store.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Request payload to create or update a store catalog product or service.
 *
 * @param code store-unique product code
 * @param description product or service description
 * @param brand optional brand name
 * @param provider optional supplier name
 * @param category catalog category
 * @param unitOfMeasure unit of sale
 * @param cashPrice cash price strictly greater than zero
 * @param creditPrice credit price greater than or equal to cash price
 * @param allowsSinglePayment whether single end-of-cycle payment is enabled
 * @param allowsInstallments whether multi-month installment financing is enabled
 * @param imageUrl optional safe image URL ({@code /assets/products/...}, {@code /uploads/...}, or base64 data URI)
 */
public record SaveProductRequest(
        @NotBlank(message = "El código es obligatorio.") @Size(max = 30) String code,
        @NotBlank(message = "La descripción es obligatoria.") @Size(max = 200) String description,
        @Size(max = 100) String brand,
        @Size(max = 150) String provider,
        @NotBlank(message = "La categoría es obligatoria.") @Size(max = 60) String category,
        @NotBlank(message = "La unidad de medida es obligatoria.") @Size(max = 30) String unitOfMeasure,
        @NotNull(message = "El precio al contado es obligatorio.")
        @DecimalMin(value = "0.01", message = "El precio al contado debe ser mayor a 0.00.")
        @Digits(integer = 12, fraction = 2, message = "El precio al contado admite como máximo 2 decimales.")
        BigDecimal cashPrice,
        @NotNull(message = "El precio a crédito es obligatorio.")
        @DecimalMin(value = "0.01", message = "El precio a crédito debe ser mayor a 0.00.")
        @Digits(integer = 12, fraction = 2, message = "El precio a crédito admite como máximo 2 decimales.")
        BigDecimal creditPrice,
        Boolean allowsSinglePayment,
        Boolean allowsInstallments,
        String imageUrl) {

    /**
     * Backward-compatible constructor omitting {@code imageUrl}.
     *
     * @param code store-unique product code
     * @param description product or service description
     * @param brand optional brand name
     * @param provider optional supplier name
     * @param category catalog category
     * @param unitOfMeasure unit of sale
     * @param cashPrice cash price strictly greater than zero
     * @param creditPrice credit price greater than or equal to cash price
     * @param allowsSinglePayment whether single end-of-cycle payment is enabled
     * @param allowsInstallments whether multi-month installment financing is enabled
     */
    public SaveProductRequest(
            String code,
            String description,
            String brand,
            String provider,
            String category,
            String unitOfMeasure,
            BigDecimal cashPrice,
            BigDecimal creditPrice,
            Boolean allowsSinglePayment,
            Boolean allowsInstallments) {
        this(
                code,
                description,
                brand,
                provider,
                category,
                unitOfMeasure,
                cashPrice,
                creditPrice,
                allowsSinglePayment,
                allowsInstallments,
                null);
    }
}
