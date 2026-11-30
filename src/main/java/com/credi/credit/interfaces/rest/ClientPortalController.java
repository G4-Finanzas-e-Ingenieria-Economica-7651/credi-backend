package com.credi.credit.interfaces.rest;

import com.credi.billing.application.AccountStatementService;
import com.credi.billing.application.dto.ClientAccountViewResponse;
import com.credi.credit.application.ClientPortalService;
import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import java.util.List;
import java.util.Objects;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Self-service REST controller strictly scoped to the authenticated {@code CLIENTE} principal.
 */
@RestController
@RequestMapping("/api/client/me")
public class ClientPortalController {

    private final AccountStatementService accountStatementService;
    private final ClientPortalService clientPortalService;

    /**
     * Constructs the client self-service portal controller.
     *
     * @param accountStatementService account summary service
     * @param clientPortalService client purchase and payment history service
     */
    public ClientPortalController(
            AccountStatementService accountStatementService,
            ClientPortalService clientPortalService) {
        this.accountStatementService = Objects.requireNonNull(
                accountStatementService, "AccountStatementService must not be null.");
        this.clientPortalService = Objects.requireNonNull(
                clientPortalService, "ClientPortalService must not be null.");
    }

    /**
     * Returns the authenticated client's consolidated account summary, amount due today, and terms.
     *
     * @param page zero-based purchase page index (defaults to 0)
     * @param size purchase page size (defaults to 20, capped at 100)
     * @return HTTP 200 client account overview
     */
    @GetMapping("/account")
    public ResponseEntity<ClientAccountViewResponse> getMyAccount(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(accountStatementService.getClientAccountView(page, size));
    }

    /**
     * Returns the authenticated client's credit purchases and installment schedules.
     *
     * @return HTTP 200 list of client purchases
     */
    @GetMapping("/purchases")
    public ResponseEntity<List<AccountPurchaseItemResponse>> getMyPurchases() {
        return ResponseEntity.ok(clientPortalService.getMyPurchases());
    }

    /**
     * Returns the authenticated client's completed payment receipts and Art. 1257 allocations.
     *
     * @return HTTP 200 list of client payment receipts
     */
    @GetMapping("/payments")
    public ResponseEntity<List<ClientPaymentRecordResponse>> getMyPayments() {
        return ResponseEntity.ok(clientPortalService.getMyPayments());
    }
}
