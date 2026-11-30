package com.credi.store.application.dto;

/**
 * Local offline-safe stock image suggestion returned by {@code GET /api/store/products/stock-images}.
 *
 * @param id stable catalog entry identifier
 * @param label localized Spanish product label
 * @param category suggested catalog category
 * @param imageUrl locally cached relative path under {@code /assets/products/}
 * @param source canonical attribution URL or public source reference
 */
public record StockImageSuggestionResponse(
        String id,
        String label,
        String category,
        String imageUrl,
        String source) {
}
