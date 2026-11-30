package com.credi.billing.interfaces.rest;

import com.credi.billing.application.AccountStatementService;
import com.credi.billing.application.dto.AccountStatementResponse;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Store-scoped REST controller exposing consolidated customer account statements.
 */
@RestController
@RequestMapping("/api/store/clients")
public class AccountStatementController {

    private final AccountStatementService accountStatementService;

    /**
     * Constructs the merchant account statement controller.
     *
     * @param accountStatementService account statement service
     */
    public AccountStatementController(AccountStatementService accountStatementService) {
        this.accountStatementService = Objects.requireNonNull(
                accountStatementService, "AccountStatementService must not be null.");
    }

    /**
     * Returns the full account statement and Art. 1257 breakdown for a store customer.
     *
     * @param id target customer UUID
     * @param page zero-based purchase page index (defaults to 0)
     * @param size purchase page size (defaults to 20, capped at 100)
     * @return HTTP 200 account statement payload
     */
    @GetMapping("/{id}/statement")
    public ResponseEntity<AccountStatementResponse> getAccountStatement(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(accountStatementService.getMerchantAccountStatement(id, page, size));
    }
}
