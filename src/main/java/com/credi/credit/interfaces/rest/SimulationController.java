package com.credi.credit.interfaces.rest;

import com.credi.credit.application.SimulationService;
import com.credi.credit.application.dto.InstallmentSimulationRequest;
import com.credi.credit.application.dto.InstallmentSimulationResponse;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller executing French-method installment simulations.
 */
@RestController
@RequestMapping("/api/store/simulations")
public class SimulationController {

    private final SimulationService simulationService;

    /**
     * Constructs the installment simulation controller.
     *
     * @param simulationService installment simulation service
     */
    public SimulationController(SimulationService simulationService) {
        this.simulationService = Objects.requireNonNull(simulationService, "SimulationService must not be null.");
    }

    /**
     * Simulates a French-method installment schedule with grace capitalization and zero closing balance.
     *
     * @param request simulation request payload
     * @return HTTP 200 complete simulation schedule
     */
    @PostMapping("/installments")
    public ResponseEntity<InstallmentSimulationResponse> simulateInstallments(
            @Valid @RequestBody InstallmentSimulationRequest request) {
        return ResponseEntity.ok(simulationService.simulateInstallments(request));
    }
}
