package com.credi.billing.interfaces.rest;

import com.credi.billing.application.CollectionService;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller querying pending cut-off statements and early settlement options
 * ready for cash-desk collection.
 */
@RestController
@RequestMapping("/api/store/collections")
public class CollectionController {

    private final CollectionService collectionService;

    /**
     * Constructs the collection query controller.
     *
     * @param collectionService collection application service
     */
    public CollectionController(CollectionService collectionService) {
        this.collectionService = Objects.requireNonNull(
                collectionService, "CollectionService must not be null.");
    }

    /**
     * Retrieves the oldest unpaid cut-off statement, early settlement options,
     * and projected post-payment credit availability for a customer on an optional evaluation date.
     *
     * @param clientId target customer UUID
     * @param paymentDate optional evaluation date ({@code YYYY-MM-DD})
     * @return HTTP 200 pending collection summary
     */
    @GetMapping("/client/{clientId}")
    public ResponseEntity<CollectionPendingSummaryResponse> getPendingCollection(
            @PathVariable UUID clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate) {
        return ResponseEntity.ok(collectionService.getPendingCollection(clientId, paymentDate));
    }

    /**
     * Retrieves the pending collection summary using query parameters for customer and evaluation date.
     *
     * @param clientId target customer UUID
     * @param paymentDate optional evaluation date ({@code YYYY-MM-DD})
     * @return HTTP 200 pending collection summary
     */
    @GetMapping("/pending")
    public ResponseEntity<CollectionPendingSummaryResponse> getPendingCollectionByQuery(
            @RequestParam UUID clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate) {
        return ResponseEntity.ok(collectionService.getPendingCollection(clientId, paymentDate));
    }
}
