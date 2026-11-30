package com.credi.credit.interfaces.rest;

import com.credi.credit.application.ClientCreditService;
import com.credi.credit.application.dto.ClientDetailResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreateClientRequest;
import com.credi.credit.application.dto.CreateClientResponse;
import com.credi.credit.application.dto.UpdateClientRequest;
import com.credi.credit.application.dto.UpdateClientStatusRequest;
import com.credi.credit.domain.model.ClientStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller managing credit customers, versioned credit lines, and statuses.
 */
@RestController
@RequestMapping("/api/store/clients")
public class ClientCreditController {

    private final ClientCreditService clientCreditService;

    /**
     * Constructs the store credit customer controller.
     *
     * @param clientCreditService customer credit application service
     */
    public ClientCreditController(ClientCreditService clientCreditService) {
        this.clientCreditService = Objects.requireNonNull(
                clientCreditService, "ClientCreditService must not be null.");
    }

    /**
     * Lists credit customers belonging to the authenticated store tenant.
     *
     * @param search optional search query parameter
     * @param q optional alias search parameter
     * @param status optional customer status filter
     * @return HTTP 200 list of store customer summaries with live debt and available credit
     */
    @GetMapping
    public ResponseEntity<List<ClientSummaryResponse>> listClients(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ClientStatus status) {
        String effectiveSearch = search != null ? search : q;
        return ResponseEntity.ok(clientCreditService.listClients(effectiveSearch, status));
    }

    /**
     * Retrieves detailed credit terms and live exposure for a customer owned by the store.
     *
     * @param id customer UUID
     * @return HTTP 200 detailed customer credit profile
     */
    @GetMapping("/{id}")
    public ResponseEntity<ClientDetailResponse> getClient(@PathVariable UUID id) {
        return ResponseEntity.ok(clientCreditService.getClient(id));
    }

    /**
     * Registers a new store customer, validates BCRP caps and Law 27291 acceptance, and activates credit.
     *
     * @param request validated onboarding payload
     * @return HTTP 201 with created client profile and one-time portal password
     */
    @PostMapping
    public ResponseEntity<CreateClientResponse> createClient(@Valid @RequestBody CreateClientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(clientCreditService.createClient(request));
    }

    /**
     * Updates a customer's profile and versions their credit condition when contractual terms change.
     *
     * @param id customer UUID
     * @param request validated update payload
     * @return HTTP 200 updated detailed customer profile
     */
    @PutMapping("/{id}")
    public ResponseEntity<ClientDetailResponse> updateClient(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateClientRequest request) {
        return ResponseEntity.ok(clientCreditService.updateClient(id, request));
    }

    /**
     * Updates a customer's credit standing ({@code ACTIVO}, {@code BLOQUEADO}, or {@code INACTIVO}).
     *
     * @param id customer UUID
     * @param request status update payload
     * @return HTTP 200 updated detailed customer profile
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<ClientDetailResponse> updateClientStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateClientStatusRequest request) {
        return ResponseEntity.ok(clientCreditService.updateClientStatus(id, request.status()));
    }
}
