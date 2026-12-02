package com.credi.billing.interfaces.rest;

import com.credi.billing.application.CollectionService;
import com.credi.billing.application.dto.CreatePaymentRequest;
import com.credi.billing.application.dto.EarlySettlementRequest;
import com.credi.billing.application.dto.PaymentReceiptResponse;
import jakarta.validation.Valid;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped cash-desk REST controller registering full and early settlements
 * under Art. 1221 and Art. 1257 C.C.
 */
@RestController
@RequestMapping("/api/store/payments")
public class PaymentController {

    private final CollectionService collectionService;

    /**
     * Constructs the payment settlement controller.
     *
     * @param collectionService collection application service
     */
    public PaymentController(CollectionService collectionService) {
        this.collectionService = Objects.requireNonNull(
                collectionService, "CollectionService must not be null.");
    }

    /**
     * Processes full settlement of an unpaid cut-off statement and emits a printable receipt.
     *
     * @param request payment tender payload
     * @return HTTP 201 official settlement receipt with updated available credit
     */
    @PostMapping
    public ResponseEntity<PaymentReceiptResponse> registerPayment(
            @Valid @RequestBody CreatePaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(collectionService.registerPayment(request));
    }

    /**
     * Processes early settlement of an unbilled single-payment purchase or upcoming cut-off statement.
     *
     * @param request early settlement tender payload
     * @return HTTP 201 official settlement receipt with updated available credit
     */
    @PostMapping("/early-settle")
    public ResponseEntity<PaymentReceiptResponse> earlySettle(
            @Valid @RequestBody EarlySettlementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(collectionService.earlySettle(request));
    }
}
