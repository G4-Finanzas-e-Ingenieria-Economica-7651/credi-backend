package com.credi.credit.application;

import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.infrastructure.security.TenantContext;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service serving read-only purchase and payment histories for the authenticated
 * customer self-service portal.
 */
@Service
public class ClientPortalService {

    private final ClienteRepository clienteRepository;
    private final ClientBalanceService clientBalanceService;

    /**
     * Constructs the client self-service portal query service.
     *
     * @param clienteRepository customer repository
     * @param clientBalanceService shared balance, purchase, and payment view helper
     */
    public ClientPortalService(
            ClienteRepository clienteRepository,
            ClientBalanceService clientBalanceService) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
    }

    /**
     * Returns all credit purchases and installment schedules for the authenticated client.
     *
     * @return chronological list of client credit purchases
     */
    @Transactional(readOnly = true)
    public List<AccountPurchaseItemResponse> getMyPurchases() {
        UUID clientId = TenantContext.requireClientId(null);
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Perfil de cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());
        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(clientId);
        return clientBalanceService.buildAccountPurchases(cliente, cond);
    }

    /**
     * Returns all completed settlement receipts for the authenticated client with Art. 1257 breakdown.
     *
     * @return payment history ordered newest first
     */
    @Transactional(readOnly = true)
    public List<ClientPaymentRecordResponse> getMyPayments() {
        UUID clientId = TenantContext.requireClientId(null);
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Perfil de cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());
        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(clientId);
        return clientBalanceService.buildClientPayments(cliente, cond);
    }
}
