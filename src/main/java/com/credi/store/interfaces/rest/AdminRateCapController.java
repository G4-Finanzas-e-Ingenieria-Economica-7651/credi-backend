package com.credi.store.interfaces.rest;

import com.credi.store.application.RateCapService;
import com.credi.store.application.dto.CreateRateCapRequest;
import com.credi.store.application.dto.RateCapResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * System Administrator REST controller for inspecting and publishing BCRP interest rate cap versions.
 */
@RestController
@RequestMapping("/api/admin/rate-caps")
public class AdminRateCapController {

    private final RateCapService rateCapService;

    /**
     * Constructs the admin rate cap controller.
     *
     * @param rateCapService rate cap management service
     */
    public AdminRateCapController(RateCapService rateCapService) {
        this.rateCapService = Objects.requireNonNull(rateCapService, "RateCapService must not be null.");
    }

    /**
     * Lists all historical and active BCRP rate cap versions.
     *
     * @return HTTP 200 list of rate cap records
     */
    @GetMapping
    public ResponseEntity<List<RateCapResponse>> listRateCaps() {
        return ResponseEntity.ok(rateCapService.listAllRateCaps());
    }

    /**
     * Publishes a new versioned BCRP interest rate cap.
     *
     * @param request rate cap specification and validity window
     * @return HTTP 201 created rate cap record
     */
    @PostMapping
    public ResponseEntity<RateCapResponse> createRateCap(@Valid @RequestBody CreateRateCapRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(rateCapService.createRateCap(request));
    }
}
