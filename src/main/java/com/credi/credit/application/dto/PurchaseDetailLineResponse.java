package com.credi.credit.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Product line item returned inside a registered purchase receipt.
 *
 * @param lineNumber 1-based line sequence within the receipt
 * @param productId catalog product UUID
 * @param productCode catalog SKU code
 * @param description product description
 * @param quantity purchased quantity
 * @param unitCreditPrice applied unit credit price
 * @param subtotal line total at credit price
 */
public record PurchaseDetailLineResponse(
        int lineNumber,
        UUID productId,
        String productCode,
        String description,
        BigDecimal quantity,
        BigDecimal unitCreditPrice,
        BigDecimal subtotal) {
}
