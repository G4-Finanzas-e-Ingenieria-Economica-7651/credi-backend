package com.credi.store.interfaces.rest;

import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.store.application.RateCapService;
import com.credi.store.application.dto.ActiveRateCapSummaryResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public regulatory endpoint exposing active BCRP interest rate caps evaluated against the system clock.
 */
@RestController
@RequestMapping("/api/rate-caps")
public class RateCapController {

    private final RateCapService rateCapService;

    /**
     * Constructs the active rate cap controller.
     *
     * @param rateCapService rate cap query service
     */
    public RateCapController(RateCapService rateCapService) {
        this.rateCapService = Objects.requireNonNull(rateCapService, "RateCapService must not be null.");
    }

    /**
     * Returns currently active BCRP compensatory and moratory rate ceilings for the requested currency.
     *
     * @param currency target currency code (defaults to {@code PEN} when omitted)
     * @return HTTP 200 active rate cap summary
     */
    @SecurityRequirements
    @GetMapping("/active")
    public ResponseEntity<ActiveRateCapSummaryResponse> getActiveRateCaps(
            @RequestParam(defaultValue = "PEN") String currency) {
        CurrencyCode parsedCurrency = CurrencyCode.fromCode(currency);
        return ResponseEntity.ok(rateCapService.getActiveRateCapSummary(parsedCurrency));
    }
}
