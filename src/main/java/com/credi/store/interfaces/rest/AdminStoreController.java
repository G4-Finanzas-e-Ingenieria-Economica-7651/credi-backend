package com.credi.store.interfaces.rest;

import com.credi.store.application.AdminStoreService;
import com.credi.store.application.StoreAffiliationService;
import com.credi.store.application.dto.ApproveAffiliationResponse;
import com.credi.store.application.dto.CreateStoreRequest;
import com.credi.store.application.dto.CreateStoreResponse;
import com.credi.store.application.dto.RejectAffiliationRequest;
import com.credi.store.application.dto.StoreAffiliationStatusResponse;
import com.credi.store.application.dto.StoreListResponse;
import com.credi.store.application.dto.StoreSummaryResponse;
import com.credi.store.application.dto.UpdateStoreStatusRequest;
import com.credi.store.domain.model.StoreStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * System Administrator REST controller for onboarding, listing, deactivating, and reactivating stores.
 */
@RestController
@RequestMapping("/api/admin/stores")
public class AdminStoreController {

    private final AdminStoreService adminStoreService;
    private final StoreAffiliationService storeAffiliationService;

    /**
     * Constructs the store management controller with store and affiliation services.
     *
     * @param adminStoreService store administration service
     * @param storeAffiliationService store affiliation onboarding service
     */
    @Autowired
    public AdminStoreController(
            AdminStoreService adminStoreService,
            StoreAffiliationService storeAffiliationService) {
        this.adminStoreService = Objects.requireNonNull(adminStoreService, "AdminStoreService must not be null.");
        this.storeAffiliationService = storeAffiliationService;
    }

    /**
     * Legacy constructor preserving compatibility with standalone controller unit tests.
     *
     * @param adminStoreService store administration service
     */
    public AdminStoreController(AdminStoreService adminStoreService) {
        this(adminStoreService, null);
    }

    /**
     * Lists stores optionally filtered by status and search term with global active/inactive totals.
     *
     * @param status optional store status filter
     * @param search optional search query parameter
     * @param q optional alias search parameter
     * @return HTTP 200 store list response
     */
    @GetMapping
    public ResponseEntity<StoreListResponse> listStores(
            @RequestParam(required = false) StoreStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String q) {
        String effectiveSearch = search != null ? search : q;
        return ResponseEntity.ok(adminStoreService.listStores(status, effectiveSearch));
    }

    /**
     * Registers a new store tenant and creates its primary store administrator user.
     *
     * @param request store registration payload
     * @return HTTP 201 with created store, admin user, and temporary password
     */
    @PostMapping
    public ResponseEntity<CreateStoreResponse> createStore(@Valid @RequestBody CreateStoreRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminStoreService.createStore(request));
    }

    /**
     * Marks an active store as {@code INACTIVA} and sets its deactivation date.
     *
     * @param id target store UUID
     * @return HTTP 200 updated store summary
     */
    @PatchMapping("/{id}/deactivate")
    public ResponseEntity<StoreSummaryResponse> deactivateStore(@PathVariable UUID id) {
        return ResponseEntity.ok(adminStoreService.updateStoreStatus(id, StoreStatus.INACTIVA));
    }

    /**
     * Reactivates an inactive store and clears its deactivation date.
     *
     * @param id target store UUID
     * @return HTTP 200 updated store summary
     */
    @PatchMapping("/{id}/reactivate")
    public ResponseEntity<StoreSummaryResponse> reactivateStore(@PathVariable UUID id) {
        return ResponseEntity.ok(adminStoreService.updateStoreStatus(id, StoreStatus.ACTIVA));
    }

    /**
     * Updates a store's operational status explicitly to {@code ACTIVA} or {@code INACTIVA}.
     *
     * @param id target store UUID
     * @param request status mutation payload
     * @return HTTP 200 updated store summary
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<StoreSummaryResponse> updateStoreStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStoreStatusRequest request) {
        return ResponseEntity.ok(adminStoreService.updateStoreStatus(id, request.status()));
    }

    /**
     * Lists public store affiliation requests ordered newest first.
     *
     * @return HTTP 200 list of store affiliation requests
     */
    @GetMapping("/affiliations")
    public ResponseEntity<List<StoreAffiliationStatusResponse>> listAffiliations() {
        return ResponseEntity.ok(requireAffiliationService().listAffiliations());
    }

    /**
     * Approves a verified affiliation request and provisions the new store and admin account.
     *
     * @param id affiliation request UUID
     * @return HTTP 200 containing the provisioned store and one-time temporary password
     */
    @PostMapping("/affiliations/{id}/approve")
    public ResponseEntity<ApproveAffiliationResponse> approveAffiliation(@PathVariable UUID id) {
        return ResponseEntity.ok(requireAffiliationService().approveAffiliation(id));
    }

    /**
     * Rejects a pending store affiliation request with a documented reason.
     *
     * @param id affiliation request UUID
     * @param request rejection reason payload
     * @return HTTP 200 updated affiliation status
     */
    @PostMapping("/affiliations/{id}/reject")
    public ResponseEntity<StoreAffiliationStatusResponse> rejectAffiliation(
            @PathVariable UUID id,
            @Valid @RequestBody RejectAffiliationRequest request) {
        return ResponseEntity.ok(requireAffiliationService().rejectAffiliation(id, request));
    }

    private StoreAffiliationService requireAffiliationService() {
        return Objects.requireNonNull(
                storeAffiliationService, "StoreAffiliationService must not be null.");
    }
}
