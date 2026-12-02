package com.credi.billing.application;

import com.credi.billing.application.dto.AccountStatementResponse;
import com.credi.billing.application.dto.ClientAccountViewResponse;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.billing.domain.model.Corte;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.iam.domain.model.Usuario;
import com.credi.iam.domain.repository.UsuarioRepository;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service assembling consolidated customer account statements for both store
 * administrators and the authenticated client self-service portal.
 */
@Service
public class AccountStatementService {

    private static final int DEFAULT_PAGE = 0;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final ClienteRepository clienteRepository;
    private final UsuarioRepository usuarioRepository;
    private final TiendaRepository tiendaRepository;
    private final ClientBalanceService clientBalanceService;
    private final Clock clock;

    /**
     * Constructs the account statement service.
     *
     * @param clienteRepository customer repository
     * @param usuarioRepository user repository for portal username lookup
     * @param tiendaRepository store repository
     * @param clientBalanceService shared balance and purchase mapper service
     * @param clock deterministic application clock
     */
    public AccountStatementService(
            ClienteRepository clienteRepository,
            UsuarioRepository usuarioRepository,
            TiendaRepository tiendaRepository,
            ClientBalanceService clientBalanceService,
            Clock clock) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.usuarioRepository = Objects.requireNonNull(usuarioRepository, "UsuarioRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Returns the merchant-facing account statement for a store-owned customer using default pagination.
     *
     * @param clientId target customer UUID
     * @return full account statement with Art. 1257 breakdown, purchase schedules, and payment receipts
     */
    @Transactional(readOnly = true)
    public AccountStatementResponse getMerchantAccountStatement(UUID clientId) {
        return getMerchantAccountStatement(clientId, DEFAULT_PAGE, DEFAULT_PAGE_SIZE);
    }

    /**
     * Returns the merchant-facing account statement for a store-owned customer with paginated purchases.
     *
     * @param clientId target customer UUID
     * @param page zero-based purchase page index
     * @param size requested purchase page size (1..100)
     * @return full account statement with Art. 1257 breakdown, paginated purchases, and payment receipts
     */
    @Transactional(readOnly = true)
    public AccountStatementResponse getMerchantAccountStatement(UUID clientId, int page, int size) {
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);
        CreditConditionDto condDto = clientBalanceService.toCreditConditionDto(cond);
        ClientBalanceService.PagedAccountPurchases purchasesPage = clientBalanceService.buildAccountPurchasesPage(
                cliente, cond, page, size);
        List<ClientPaymentRecordResponse> payments = clientBalanceService.buildClientPayments(cliente, cond);

        String username = cliente.getUserId() == null
                ? ""
                : usuarioRepository.findById(cliente.getUserId()).map(Usuario::getCorreo).orElse("");
        ClientSummaryResponse clientSummary = clientBalanceService.toClientSummary(cliente, cond, exposure, username);
        String storeName = resolveStoreName(cliente.getStoreId());

        PaymentAllocationBreakdownDto breakdown = new PaymentAllocationBreakdownDto(
                exposure.lateFeeInterest(),
                exposure.compensatoryInterest(),
                exposure.principalDue(),
                exposure.totalPayableToday());

        Corte headerCutoff = exposure.oldestUnpaidCutoff() != null
                ? exposure.oldestUnpaidCutoff()
                : exposure.latestClosedCutoff();

        LocalDateTime cutOffDateTime = headerCutoff != null ? headerCutoff.getFechaHoraCorte() : null;
        LocalDate paymentDueDate = headerCutoff != null ? headerCutoff.getFechaPago() : null;

        UUID oldestUnpaidId = exposure.oldestUnpaidCutoff() != null
                ? exposure.oldestUnpaidCutoff().getIdCorte()
                : null;

        String statusBadge = resolveStatusBadge(exposure.healthStatus(), exposure.overdueDays());

        return new AccountStatementResponse(
                clientSummary,
                storeName,
                LocalDate.now(clock),
                exposure.overdueDays(),
                cutOffDateTime,
                paymentDueDate,
                statusBadge,
                exposure.totalPayableToday(),
                exposure.statementBaseTotal(),
                breakdown,
                cond.getLimiteCredito(),
                exposure.currentDebt(),
                exposure.availableCredit(),
                oldestUnpaidId,
                condDto,
                purchasesPage.items(),
                payments,
                exposure.upcomingCutoffsTotal(),
                exposure.nextUpcomingDueDate(),
                purchasesPage.page(),
                purchasesPage.size(),
                purchasesPage.totalElements(),
                purchasesPage.totalPages(),
                exposure.projectedUpcomingTotal(),
                exposure.projectedUpcomingDueDate(),
                exposure.projectedUpcomingItemCount());
    }

    /**
     * Returns the authenticated client's self-service account summary using default pagination.
     *
     * @return client portal account overview
     */
    @Transactional(readOnly = true)
    public ClientAccountViewResponse getClientAccountView() {
        return getClientAccountView(DEFAULT_PAGE, DEFAULT_PAGE_SIZE);
    }

    /**
     * Returns the authenticated client's self-service account summary scoped strictly via JWT.
     *
     * @param page zero-based purchase page index
     * @param size requested purchase page size (1..100)
     * @return client portal account overview with paginated purchases
     */
    @Transactional(readOnly = true)
    public ClientAccountViewResponse getClientAccountView(int page, int size) {
        UUID clientId = TenantContext.requireClientId(null);
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Perfil de cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);
        CreditConditionDto condDto = clientBalanceService.toCreditConditionDto(cond);
        ClientBalanceService.PagedAccountPurchases purchasesPage = clientBalanceService.buildAccountPurchasesPage(
                cliente, cond, page, size);
        String storeName = resolveStoreName(cliente.getStoreId());

        PaymentAllocationBreakdownDto breakdown = new PaymentAllocationBreakdownDto(
                exposure.lateFeeInterest(),
                exposure.compensatoryInterest(),
                exposure.principalDue(),
                exposure.totalPayableToday());

        Corte headerCutoff = exposure.oldestUnpaidCutoff() != null
                ? exposure.oldestUnpaidCutoff()
                : exposure.latestClosedCutoff();
        LocalDate dueDate = headerCutoff != null ? headerCutoff.getFechaPago() : null;

        return new ClientAccountViewResponse(
                storeName,
                cliente.getNombres(),
                cliente.getNombreCompleto(),
                cliente.getCodigoCliente(),
                cliente.getNumeroDocumento(),
                cond.getMoneda(),
                dueDate,
                exposure.overdueDays(),
                exposure.totalPayableToday(),
                breakdown,
                cond.getLimiteCredito(),
                exposure.currentDebt(),
                exposure.availableCredit(),
                purchasesPage.items(),
                condDto,
                exposure.upcomingCutoffsTotal(),
                exposure.nextUpcomingDueDate(),
                purchasesPage.page(),
                purchasesPage.size(),
                purchasesPage.totalElements(),
                purchasesPage.totalPages(),
                exposure.projectedUpcomingTotal(),
                exposure.projectedUpcomingDueDate(),
                exposure.projectedUpcomingItemCount());
    }

    private String resolveStatusBadge(ClientHealthStatus healthStatus, int overdueDays) {
        if (healthStatus == ClientHealthStatus.BLOQUEADO) {
            return "Bloqueado";
        }
        if (healthStatus == ClientHealthStatus.CON_ATRASO) {
            return overdueDays > 0 ? "Con atraso · " + overdueDays + " días" : "Con atraso";
        }
        return "Al día";
    }

    private String resolveStoreName(UUID storeId) {
        return tiendaRepository.findById(storeId)
                .map(Tienda::getNombreComercial)
                .orElse("Tienda Credi");
    }
}
