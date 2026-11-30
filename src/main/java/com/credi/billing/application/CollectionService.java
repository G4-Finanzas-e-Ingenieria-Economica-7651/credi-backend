package com.credi.billing.application;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import com.credi.billing.application.dto.CreatePaymentRequest;
import com.credi.billing.application.dto.PaymentAllocationBreakdownDto;
import com.credi.billing.application.dto.PaymentReceiptResponse;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.billing.domain.service.PaymentAllocationResult;
import com.credi.billing.domain.service.PaymentAllocationService;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.Money;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service orchestrating cash-desk collections under Art. 1221 C.C. (no partial
 * payments) and Art. 1257 C.C. (mora, compensatory interest, capital imputation order).
 */
@Service
public class CollectionService {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final ClienteRepository clienteRepository;
    private final CompraRepository compraRepository;
    private final CuotaRepository cuotaRepository;
    private final CorteRepository corteRepository;
    private final ItemCorteRepository itemCorteRepository;
    private final PagoRepository pagoRepository;
    private final TiendaRepository tiendaRepository;
    private final ClientBalanceService clientBalanceService;
    private final FinancialEngine financialEngine;
    private final PaymentAllocationService paymentAllocationService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the collection and settlement service.
     *
     * @param clienteRepository customer repository
     * @param compraRepository credit purchase repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository billed statement item repository
     * @param pagoRepository payment receipt repository
     * @param tiendaRepository store repository
     * @param clientBalanceService shared balance computation helper
     * @param financialEngine pure domain financial engine
     * @param paymentAllocationService Peruvian Civil Code payment allocation service
     * @param auditLogService sanitized audit trail service
     * @param clock deterministic application clock
     */
    public CollectionService(
            ClienteRepository clienteRepository,
            CompraRepository compraRepository,
            CuotaRepository cuotaRepository,
            CorteRepository corteRepository,
            ItemCorteRepository itemCorteRepository,
            PagoRepository pagoRepository,
            TiendaRepository tiendaRepository,
            ClientBalanceService clientBalanceService,
            FinancialEngine financialEngine,
            PaymentAllocationService paymentAllocationService,
            AuditLogService auditLogService,
            Clock clock) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.compraRepository = Objects.requireNonNull(compraRepository, "CompraRepository must not be null.");
        this.cuotaRepository = Objects.requireNonNull(cuotaRepository, "CuotaRepository must not be null.");
        this.corteRepository = Objects.requireNonNull(corteRepository, "CorteRepository must not be null.");
        this.itemCorteRepository = Objects.requireNonNull(
                itemCorteRepository, "ItemCorteRepository must not be null.");
        this.pagoRepository = Objects.requireNonNull(pagoRepository, "PagoRepository must not be null.");
        this.tiendaRepository = Objects.requireNonNull(tiendaRepository, "TiendaRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.paymentAllocationService = Objects.requireNonNull(
                paymentAllocationService, "PaymentAllocationService must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Loads the oldest unpaid cut-off statement ready for collection and projects available credit after payment.
     *
     * <p>Returns a zeroed summary ({@code cutOffId == null}) when the client has no pending cut-off
     * statements so callers render an empty state cleanly without HTTP 404 resource errors.</p>
     *
     * @param clientId target customer UUID
     * @return collection summary with Art. 1257 breakdown and post-payment available credit projection
     * @throws ResourceNotFoundException if the customer does not exist
     */
    @Transactional(readOnly = true)
    public CollectionPendingSummaryResponse getPendingCollection(UUID clientId) {
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(clientId);
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);

        LocalDate today = LocalDate.now(clock);
        List<Corte> unpaid = corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO));
        List<Corte> dueOrOverdue = unpaid.stream()
                .filter(c -> !c.getFechaPago().isAfter(today))
                .toList();
        List<Corte> upcoming = unpaid.stream()
                .filter(c -> c.getFechaPago().isAfter(today))
                .toList();

        BigDecimal upcomingTotal = upcoming.stream()
                .map(Corte::getTotalCorte)
                .reduce(ZERO_MONEY, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        LocalDate upcomingDueDate = upcoming.isEmpty() ? null : upcoming.get(0).getFechaPago();

        if (dueOrOverdue.isEmpty()) {
            PaymentAllocationBreakdownDto emptyBreakdown = new PaymentAllocationBreakdownDto(
                    ZERO_MONEY, ZERO_MONEY, ZERO_MONEY, ZERO_MONEY);
            return new CollectionPendingSummaryResponse(
                    null,
                    cliente.getIdCliente(),
                    cliente.getCodigoCliente(),
                    cliente.getNombreCompleto(),
                    cliente.getNumeroDocumento(),
                    cliente.getTelefono(),
                    cond.getMoneda(),
                    null,
                    0,
                    cond.getLimiteCredito(),
                    exposure.availableCredit(),
                    ZERO_MONEY,
                    emptyBreakdown,
                    ZERO_MONEY,
                    exposure.availableCredit(),
                    upcomingTotal,
                    upcomingDueDate);
        }

        Corte oldestCutoff = dueOrOverdue.get(0);

        BigDecimal mora = financialEngine.calculateMoratoryInterest(
                oldestCutoff.getTotalCorte(), cond.toMoratoryInterestRate(), oldestCutoff.getFechaPago(), today);
        int overdueDays = today.isAfter(oldestCutoff.getFechaPago())
                ? CommercialCalendar.daysBetween(oldestCutoff.getFechaPago(), today)
                : 0;

        BigDecimal totalDueToday = oldestCutoff.getTotalCorte().add(mora).setScale(2, RoundingMode.HALF_UP);
        PaymentAllocationBreakdownDto breakdown = new PaymentAllocationBreakdownDto(
                mora,
                oldestCutoff.getInteresCompensatorio(),
                oldestCutoff.getCapitalExigible(),
                totalDueToday);

        BigDecimal projectedDebt = exposure.currentDebt().subtract(totalDueToday);
        if (projectedDebt.compareTo(BigDecimal.ZERO) < 0) {
            projectedDebt = ZERO_MONEY;
        }
        BigDecimal projectedAvailable = financialEngine.calculateAvailableCredit(
                cond.getLimiteCredito(), projectedDebt);

        return new CollectionPendingSummaryResponse(
                oldestCutoff.getIdCorte(),
                cliente.getIdCliente(),
                cliente.getCodigoCliente(),
                cliente.getNombreCompleto(),
                cliente.getNumeroDocumento(),
                cliente.getTelefono(),
                cond.getMoneda(),
                oldestCutoff.getFechaPago(),
                overdueDays,
                cond.getLimiteCredito(),
                exposure.availableCredit(),
                totalDueToday,
                breakdown,
                ZERO_MONEY,
                projectedAvailable,
                upcomingTotal,
                upcomingDueDate);
    }

    /**
     * Validates Art. 1221 C.C. full settlement, applies Art. 1257 C.C. allocation, closes billed
     * items and statements, unblocks recovered customers, and returns the printable receipt.
     *
     * @param request collection tender payload
     * @return official payment receipt including updated available credit
     */
    @Transactional
    public PaymentReceiptResponse registerPayment(CreatePaymentRequest request) {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        Corte corte = corteRepository.findById(request.cutOffId())
                .orElseThrow(() -> new ResourceNotFoundException("Lista de pago al corte no encontrada."));

        Cliente cliente = clienteRepository.findById(corte.getClienteId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente asociado al corte no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        LocalDate today = LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);

        BigDecimal mora = financialEngine.calculateMoratoryInterest(
                corte.getTotalCorte(), cond.toMoratoryInterestRate(), corte.getFechaPago(), today);
        BigDecimal totalDue = corte.getTotalCorte().add(mora).setScale(2, RoundingMode.HALF_UP);

        PaymentAllocationResult allocation;
        try {
            allocation = paymentAllocationService.allocatePayment(
                    corte, mora, request.amountReceived(), request.paymentMethod(), request.operationNumber());
        } catch (BusinessRuleViolationException ex) {
            throw translateAllocationError(ex, totalDue, cond, request);
        }

        String receiptCode = formatReceiptCode(pagoRepository.nextFolioSequence());
        Pago pago = new Pago(
                corte,
                principal.userId(),
                now,
                allocation.totalPaid(),
                allocation.moratoryInterestAllocated(),
                allocation.compensatoryInterestAllocated(),
                allocation.capitalAllocated(),
                allocation.paymentMethod(),
                allocation.operationNumber(),
                receiptCode);
        Pago savedPago = pagoRepository.save(pago);

        corte.setEstado(CutoffStatus.PAGADO);
        corteRepository.save(corte);

        List<ItemCorte> items = itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corte.getIdCorte());
        for (ItemCorte item : items) {
            if (item.getTipoItem() == CutoffItemType.COMPRA && item.getCompraId() != null) {
                compraRepository.findById(item.getCompraId()).ifPresent(compra -> {
                    compra.setEstado(PurchaseStatus.CANCELADA);
                    compraRepository.save(compra);
                });
            } else if (item.getTipoItem() == CutoffItemType.CUOTA && item.getCuotaId() != null) {
                cuotaRepository.findById(item.getCuotaId()).ifPresent(cuota -> {
                    cuota.setEstado(InstallmentStatus.PAGADA);
                    cuotaRepository.save(cuota);
                    markParentPurchasePaidIfComplete(cuota);
                });
            }
        }

        if (cliente.getEstado() == ClientStatus.BLOQUEADO) {
            boolean hasRemainingOverdue = corteRepository
                    .findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                            cliente.getIdCliente(), List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO))
                    .stream()
                    .anyMatch(open -> today.isAfter(open.getFechaPago()));
            if (!hasRemainingOverdue) {
                cliente.setEstado(ClientStatus.ACTIVO);
                clienteRepository.save(cliente);
            }
        }

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("cliente", cliente.getCodigoCliente());
        auditDetails.put("montoTotal", savedPago.getMontoTotal());
        auditDetails.put("medioPago", savedPago.getMedioPago().name());
        auditDetails.put("interesMoratorio", savedPago.getInteresMoratorio());
        auditDetails.put("interesCompensatorio", savedPago.getInteresCompensatorio());
        auditDetails.put("capital", savedPago.getCapital());
        auditDetails.put("codigoComprobante", savedPago.getCodigoComprobante());
        auditLogService.logCurrent("REGISTRAR_PAGO", "PAGO", savedPago.getIdPago(), auditDetails);

        clientBalanceService.invalidateExposureCache(cliente.getIdCliente());
        ClientBalanceService.ClientExposureSnapshot updatedExposure =
                clientBalanceService.computeExposure(cliente, cond);
        String storeName = tiendaRepository.findById(cliente.getStoreId())
                .map(Tienda::getNombreComercial)
                .orElse("Tienda Credi");

        PaymentAllocationBreakdownDto breakdownDto = new PaymentAllocationBreakdownDto(
                savedPago.getInteresMoratorio(),
                savedPago.getInteresCompensatorio(),
                savedPago.getCapital(),
                savedPago.getMontoTotal());

        return new PaymentReceiptResponse(
                savedPago.getIdPago(),
                corte.getIdCorte(),
                storeName,
                cliente.getIdCliente(),
                cliente.getCodigoCliente(),
                cliente.getNombreCompleto(),
                cliente.getNumeroDocumento(),
                cond.getMoneda(),
                savedPago.getFechaHora(),
                savedPago.getMedioPago(),
                savedPago.getNroOperacion(),
                breakdownDto,
                ZERO_MONEY,
                updatedExposure.availableCredit(),
                savedPago.getCodigoComprobante());
    }

    private String formatReceiptCode(long sequence) {
        return sequence < 10_000L
                ? String.format("PAG-%04d", sequence)
                : "PAG-" + sequence;
    }

    private void markParentPurchasePaidIfComplete(Cuota settledCuota) {
        UUID finId = settledCuota.getFinanciamiento().getIdFinanciamiento();
        boolean allPaid = cuotaRepository.findByFinanciamientoIdFinanciamientoOrderByNumeroCuotaAsc(finId)
                .stream()
                .allMatch(c -> c.getEstado() == InstallmentStatus.PAGADA);
        if (allPaid) {
            Compra parentPurchase = settledCuota.getFinanciamiento().getCompra();
            parentPurchase.setEstado(PurchaseStatus.CANCELADA);
            compraRepository.save(parentPurchase);
        }
    }

    private BusinessRuleViolationException translateAllocationError(
            BusinessRuleViolationException original,
            BigDecimal totalDue,
            CondicionCrediticia cond,
            CreatePaymentRequest request) {
        return switch (original.getErrorCode()) {
            case "PARTIAL_PAYMENT_REJECTED" -> new BusinessRuleViolationException(
                    "PARTIAL_PAYMENT_REJECTED",
                    "Pago rechazado: no se aceptan pagos parciales. Total a pagar: "
                            + Money.of(totalDue, cond.getMoneda()).formatted());
            case "PAYMENT_EXCEEDS_TOTAL_DUE" -> new BusinessRuleViolationException(
                    "PAYMENT_EXCEEDS_TOTAL_DUE",
                    "El monto ingresado supera el saldo exacto exigible: "
                            + Money.of(totalDue, cond.getMoneda()).formatted());
            case "OPERATION_NUMBER_REQUIRED" -> new BusinessRuleViolationException(
                    "OPERATION_NUMBER_REQUIRED",
                    "Debe ingresar el número de operación para pagos con " + request.paymentMethod() + ".");
            case "CUTOFF_ALREADY_PAID" -> new BusinessRuleViolationException(
                    "CUTOFF_ALREADY_PAID",
                    "Esta lista de pago al corte ya fue cancelada anteriormente.");
            default -> original;
        };
    }
}
