package com.credi.credit.interfaces.rest;

import com.credi.credit.application.PurchaseService;
import com.credi.credit.application.dto.CreatePurchaseRequest;
import com.credi.credit.application.dto.PurchaseRecordResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped point-of-sale REST controller for registering and querying credit purchases.
 */
@RestController
@RequestMapping("/api/store/purchases")
public class PurchaseController {

    private final PurchaseService purchaseService;

    /**
     * Constructs the credit purchase controller.
     *
     * @param purchaseService point-of-sale purchase service
     */
    public PurchaseController(PurchaseService purchaseService) {
        this.purchaseService = Objects.requireNonNull(purchaseService, "PurchaseService must not be null.");
    }

    /**
     * Lists credit purchases originated in the authenticated store, optionally filtered by customer.
     *
     * @param clientId optional customer UUID filter
     * @return HTTP 200 list of purchase receipts ordered newest first
     */
    @GetMapping
    public ResponseEntity<List<PurchaseRecordResponse>> listPurchases(
            @RequestParam(required = false) UUID clientId) {
        return ResponseEntity.ok(purchaseService.listPurchases(clientId));
    }

    /**
     * Registers a point-of-sale credit purchase validating credit line, blocks, and item modalities.
     *
     * @param request validated cart and modality request
     * @return HTTP 201 registered purchase receipt with updated available credit
     */
    @PostMapping
    public ResponseEntity<PurchaseRecordResponse> createPurchase(
            @Valid @RequestBody CreatePurchaseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(purchaseService.createPurchase(request));
    }
}
