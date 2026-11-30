package com.credi.billing.interfaces.rest;

import com.credi.billing.application.CutOffService;
import com.credi.billing.application.dto.CutoffDetailResponse;
import com.credi.billing.application.dto.CutoffOverviewResponse;
import com.credi.billing.application.dto.GenerateCutoffsRequest;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller for managing billing cut-off payment statements.
 */
@RestController
@RequestMapping("/api/store/cutoffs")
public class CutOffController {

    private final CutOffService cutOffService;

    /**
     * Constructs the cut-off billing controller.
     *
     * @param cutOffService billing cut-off service
     */
    public CutOffController(CutOffService cutOffService) {
        this.cutOffService = Objects.requireNonNull(cutOffService, "CutOffService must not be null.");
    }

    /**
     * Returns the store's generated cut-off statements for the specified or latest billing cycle.
     *
     * @param cycleDate optional cycle date filter ({@code YYYY-MM-DD})
     * @param cycle optional alias cycle parameter
     * @return HTTP 200 cut-off overview payload
     */
    @GetMapping
    public ResponseEntity<CutoffOverviewResponse> getCutoffs(
            @RequestParam(required = false) String cycleDate,
            @RequestParam(required = false) String cycle) {
        String effectiveCycle = cycleDate != null ? cycleDate : cycle;
        return ResponseEntity.ok(cutOffService.getCutoffs(effectiveCycle));
    }

    /**
     * Generates cut-off payment lists for all eligible unbilled store items in the target cycle.
     *
     * @param request optional reference or cycle date override
     * @return HTTP 200 updated cut-off overview payload
     */
    @PostMapping("/generate")
    public ResponseEntity<CutoffOverviewResponse> generateCutoffs(
            @RequestBody(required = false) GenerateCutoffsRequest request) {
        return ResponseEntity.ok(cutOffService.generateCutoffs(request));
    }

    /**
     * Returns itemized billing lines and separate moratory interest for a specific cut-off statement.
     *
     * @param id cut-off statement UUID
     * @return HTTP 200 detailed statement payload
     */
    @GetMapping("/{id}")
    public ResponseEntity<CutoffDetailResponse> getCutoffDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(cutOffService.getCutoffDetail(id));
    }
}
