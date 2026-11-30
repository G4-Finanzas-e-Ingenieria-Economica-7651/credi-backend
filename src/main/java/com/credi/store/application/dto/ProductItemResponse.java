package com.credi.store.application.dto;

import com.credi.store.domain.model.ProductStatus;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Catalog product or service DTO exposed to store catalog and POS workflows.
 *
 * @param id product UUID
 * @param storeId owning store UUID
 * @param code store-unique catalog code
 * @param description product or service description
 * @param brand optional brand name
 * @param provider optional supplier name
 * @param category catalog category
 * @param unitOfMeasure unit of measure
 * @param imageUrl relative asset path or base64 data URI
 * @param cashPrice cash list price
 * @param creditPrice credit list price
 * @param allowsSinglePayment single end-of-cycle payment eligibility flag
 * @param allowsInstallments monthly installment financing eligibility flag
 * @param status logical catalog availability status
 */
public record ProductItemResponse(
        UUID id,
        UUID storeId,
        String code,
        String description,
        String brand,
        String provider,
        String category,
        String unitOfMeasure,
        String imageUrl,
        BigDecimal cashPrice,
        BigDecimal creditPrice,
        boolean allowsSinglePayment,
        boolean allowsInstallments,
        ProductStatus status) {
}
