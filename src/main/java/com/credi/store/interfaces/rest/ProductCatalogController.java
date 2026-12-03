package com.credi.store.interfaces.rest;

import com.credi.store.application.ProductCatalogService;
import com.credi.store.application.StockImageSearchService;
import com.credi.store.application.dto.ProductItemResponse;
import com.credi.store.application.dto.SaveProductRequest;
import com.credi.store.application.dto.StockImageSuggestionResponse;
import com.credi.store.application.dto.UpdateProductStatusRequest;
import com.credi.store.domain.model.ProductStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Store-scoped REST controller managing catalog products, prices, credit modalities, and thumbnails.
 */
@RestController
@RequestMapping("/api/store/products")
public class ProductCatalogController {

    private final ProductCatalogService productCatalogService;
    private final StockImageSearchService stockImageSearchService;

    /**
     * Constructs the store product catalog controller.
     *
     * @param productCatalogService catalog management service
     * @param stockImageSearchService offline-safe stock image suggestion service
     */
    public ProductCatalogController(
            ProductCatalogService productCatalogService,
            StockImageSearchService stockImageSearchService) {
        this.productCatalogService = Objects.requireNonNull(
                productCatalogService, "ProductCatalogService must not be null.");
        this.stockImageSearchService = Objects.requireNonNull(
                stockImageSearchService, "StockImageSearchService must not be null.");
    }

    /**
     * Searches locally cached real stock product photos matching a Spanish query.
     *
     * @param q optional product name or keyword query
     * @param limit maximum number of returned image suggestions (default 8)
     * @return HTTP 200 list of matching local stock photo suggestions
     */
    @GetMapping("/stock-images")
    @PreAuthorize("hasAnyRole('ADMIN_NEGOCIO', 'ADMIN_SISTEMA')")
    public ResponseEntity<List<StockImageSuggestionResponse>> searchStockImages(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "8") int limit) {
        return ResponseEntity.ok(stockImageSearchService.search(q, limit));
    }

    /**
     * Lists catalog products belonging to the authenticated store tenant.
     *
     * @param search optional search query parameter
     * @param q optional alias search parameter
     * @param category optional category filter
     * @param includeInactive whether deactivated ({@code BAJA}) products are included when {@code status} is omitted
     * @param status optional exact {@link ProductStatus} filter ({@code ACTIVO}, {@code AGOTADO}, or {@code BAJA})
     * @return HTTP 200 list of store products
     */
    @GetMapping
    public ResponseEntity<List<ProductItemResponse>> listProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(required = false) ProductStatus status) {
        String effectiveSearch = search != null ? search : q;
        List<ProductItemResponse> products = status == null
                ? productCatalogService.listProducts(effectiveSearch, category, includeInactive)
                : productCatalogService.listProducts(effectiveSearch, category, includeInactive, status);
        return ResponseEntity.ok(products);
    }

    /**
     * Creates a new catalog product or service in the authenticated store.
     *
     * @param request validated product creation payload
     * @return HTTP 201 created product DTO
     */
    @PostMapping
    public ResponseEntity<ProductItemResponse> createProduct(@Valid @RequestBody SaveProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productCatalogService.createProduct(request));
    }

    /**
     * Updates an existing catalog product owned by the authenticated store.
     *
     * @param id product UUID
     * @param request validated product update payload
     * @return HTTP 200 updated product DTO
     */
    @PutMapping("/{id}")
    public ResponseEntity<ProductItemResponse> updateProduct(
            @PathVariable UUID id,
            @Valid @RequestBody SaveProductRequest request) {
        return ResponseEntity.ok(productCatalogService.updateProduct(id, request));
    }

    /**
     * Updates a catalog product's logical status across {@code ACTIVO}, {@code AGOTADO}, and {@code BAJA}.
     *
     * @param id product UUID
     * @param request target product status payload
     * @return HTTP 200 updated product DTO
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<ProductItemResponse> updateProductStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateProductStatusRequest request) {
        return ResponseEntity.ok(productCatalogService.updateProductStatus(id, request.status()));
    }

    /**
     * Uploads and stores a validated JPG or PNG thumbnail (max 2 MB) for a store product.
     *
     * @param id product UUID
     * @param file multipart image file
     * @return HTTP 200 updated product DTO with stored {@code imageUrl}
     */
    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProductItemResponse> uploadImage(
            @PathVariable UUID id,
            @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(productCatalogService.uploadProductImage(id, file));
    }
}
