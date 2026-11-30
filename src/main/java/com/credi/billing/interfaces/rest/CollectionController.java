package com.credi.billing.interfaces.rest;

import com.credi.billing.application.CollectionService;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller querying pending cut-off statements ready for cash-desk collection.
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
     * Retrieves the oldest unpaid cut-off statement and projected post-payment credit availability.
     *
     * @param clientId target customer UUID
     * @return HTTP 200 pending collection summary
     */
    @GetMapping("/client/{clientId}")
    public ResponseEntity<CollectionPendingSummaryResponse> getPendingCollection(@PathVariable UUID clientId) {
        return ResponseEntity.ok(collectionService.getPendingCollection(clientId));
    }
}
