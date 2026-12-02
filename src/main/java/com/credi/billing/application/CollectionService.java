package com.credi.billing.application;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.dto.CollectionItemDetailDto;
import com.credi.billing.application.dto.CollectionPendingSummaryResponse;
import com.credi.billing.application.dto.CreatePaymentRequest;
import com.credi.billing.application.dto.EarlySettlementOptionDto;
import com.credi.billing.application.dto.EarlySettlementRequest;
import com.credi.billing.application.dto.EarlySettlementTargetType;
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
import com.credi.credit.application.CutoffOverdueCalculator;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.domain.valueobject.InterestRate;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service orchestrating cash-desk collections under Art. 1221 C.C. (no partial
 * payments), Art. 1257 C.C. (mora, compensatory interest, capital imputation order),
 * overdue compensatory evaluation, and early settlements.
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
    private final CutoffOverdueCalculator cutoffOverdueCalculator;
    private final PaymentAllocationService paymentAllocationService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the collection and settlement service with a default overdue calculator.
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
        this(
                clienteRepository,
                compraRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                tiendaRepository,
                clientBalanceService,
                financialEngine,
                new CutoffOverdueCalculator(itemCorteRepository, compraRepository, cuotaRepository, financialEngine),
                paymentAllocationService,
                auditLogService,
                clock);
    }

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
     * @param cutoffOverdueCalculator shared overdue compensatory and mora evaluator
     * @param paymentAllocationService Peruvian Civil Code payment allocation service
     * @param auditLogService sanitized audit trail service
     * @param clock deterministic application clock
     */
    @Autowired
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
            CutoffOverdueCalculator cutoffOverdueCalculator,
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
        this.cutoffOverdueCalculator = Objects.requireNonNull(
                cutoffOverdueCalculator, "CutoffOverdueCalculator must not be null.");
        this.paymentAllocationService = Objects.requireNonNull(
                paymentAllocationService, "PaymentAllocationService must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Loads the oldest unpaid cut-off statement ready for collection on the current clock date.
     *
     * @param clientId target customer UUID
     * @return collection summary with Art. 1257 breakdown and post-payment available credit projection
     * @throws ResourceNotFoundException if the customer does not exist
     */
    @Transactional(readOnly = true)
    public CollectionPendingSummaryResponse getPendingCollection(UUID clientId) {
        return getPendingCollection(clientId, null);
    }

    /**
     * Loads the oldest unpaid cut-off statement ready for collection and early settlement options
     * evaluated on {@code paymentDate} (or the application clock date when {@code null}).
     *
     * @param clientId target customer UUID
     * @param paymentDate optional evaluation date overriding the application clock
     * @return collection summary with Art. 1257 breakdown, item details, and early settlement options
     * @throws ResourceNotFoundException if the customer does not exist
     * @throws BusinessRuleViolationException if {@code paymentDate} precedes an included item's purchase date
     */
    @Transactional(readOnly = true)
    public CollectionPendingSummaryResponse getPendingCollection(UUID clientId, LocalDate paymentDate) {
        Cliente cliente = clienteRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(clientId);
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);

        LocalDate today = LocalDate.now(clock);
        LocalDate effectiveDate = paymentDate != null ? paymentDate : today;
        List<Corte> unpaid = corteRepository.findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                clientId, List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO));
        List<Corte> dueOrOverdue = unpaid.stream()
                .filter(c -> !c.getFechaPago().isAfter(effectiveDate))
                .toList();
        // Rate badges show the version agreed for the statement being collected, not later edits.
        CondicionCrediticia labelCond = dueOrOverdue.isEmpty()
                ? cond
                : cutoffOverdueCalculator.resolveForCutoff(dueOrOverdue.get(0), cond);
        String compRateLabel = CutoffOverdueCalculator.formatRateLabel(labelCond.toCompensatoryInterestRate());
        String moraRateLabel = CutoffOverdueCalculator.formatRateLabel(labelCond.toMoratoryInterestRate());
        List<Corte> upcoming = unpaid.stream()
                .filter(c -> c.getFechaPago().isAfter(effectiveDate))
                .toList();

        BigDecimal upcomingTotal = upcoming.stream()
                .map(Corte::getTotalCorte)
                .reduce(ZERO_MONEY, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        LocalDate upcomingDueDate = upcoming.isEmpty() ? null : upcoming.get(0).getFechaPago();

        List<EarlySettlementOptionDto> earlyOptions = buildEarlySettlementOptions(
                clientId, cond, upcoming, effectiveDate);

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
                    upcomingDueDate,
                    effectiveDate,
                    compRateLabel,
                    moraRateLabel,
                    ZERO_MONEY,
                    ZERO_MONEY,
                    List.of(),
                    earlyOptions);
        }

        Corte oldestCutoff = dueOrOverdue.get(0);
        CutoffOverdueCalculator.CutoffOverdueEvaluation eval =
                cutoffOverdueCalculator.evaluate(oldestCutoff, cond, effectiveDate);
        if (eval.earliestPurchaseDate() != null && effectiveDate.isBefore(eval.earliestPurchaseDate())) {
            throw invalidPaymentDateException(effectiveDate, eval.earliestPurchaseDate());
        }

        List<CollectionItemDetailDto> itemDetails = eval.items().stream()
                .map(i -> new CollectionItemDetailDto(
                        i.ticketCode(),
                        i.description(),
                        i.itemType(),
                        i.purchaseDate(),
                        i.dueDate(),
                        i.originalDays(),
                        i.overdueDays(),
                        i.capital(),
                        i.originalCompensatory(),
                        i.overdueCompensatory(),
                        i.totalDue()))
                .toList();

        PaymentAllocationBreakdownDto breakdown = new PaymentAllocationBreakdownDto(
                eval.moratoryInterest(),
                eval.totalCompensatory(),
                eval.capital(),
                eval.totalDue());

        CutoffOverdueCalculator.CutoffOverdueEvaluation todayEval = effectiveDate.equals(today)
                ? eval
                : cutoffOverdueCalculator.evaluate(oldestCutoff, cond, today);
        BigDecimal projectedDebt = exposure.currentDebt().subtract(todayEval.totalDue());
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
                eval.overdueDays(),
                cond.getLimiteCredito(),
                exposure.availableCredit(),
                eval.totalDue(),
                breakdown,
                ZERO_MONEY,
                projectedAvailable,
                upcomingTotal,
                upcomingDueDate,
                effectiveDate,
                compRateLabel,
                moraRateLabel,
                eval.originalCompensatory(),
                eval.overdueCompensatory(),
                itemDetails,
                earlyOptions);
    }

    /**
     * Validates Art. 1221 C.C. full settlement, applies Art. 1257 C.C. allocation including
     * overdue compensatory interest, closes billed items and statements, unblocks recovered customers,
     * and returns the printable receipt.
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
        LocalDate effectiveDate = request.paymentDate() != null ? request.paymentDate() : LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);

        CutoffOverdueCalculator.CutoffOverdueEvaluation eval =
                cutoffOverdueCalculator.evaluate(corte, cond, effectiveDate);
        if (eval.earliestPurchaseDate() != null && effectiveDate.isBefore(eval.earliestPurchaseDate())) {
            throw invalidPaymentDateException(effectiveDate, eval.earliestPurchaseDate());
        }

        PaymentAllocationResult allocation;
        try {
            allocation = paymentAllocationService.allocatePayment(
                    corte,
                    eval.moratoryInterest(),
                    eval.overdueCompensatory(),
                    request.amountReceived(),
                    request.paymentMethod(),
                    request.operationNumber());
        } catch (BusinessRuleViolationException ex) {
            throw translateAllocationError(ex, eval.totalDue(), cond, request.paymentMethod());
        }

        String receiptCode = formatReceiptCode(pagoRepository.nextFolioSequence());
        Pago pago = new Pago(
                corte,
                principal.userId(),
                now,
                allocation.totalPaid(),
                allocation.moratoryInterestAllocated(),
                allocation.compensatoryInterestAllocated(),
                eval.overdueCompensatory(),
                allocation.capitalAllocated(),
                allocation.paymentMethod(),
                allocation.operationNumber(),
                receiptCode);
        Pago savedPago = pagoRepository.save(pago);

        corte.setEstado(CutoffStatus.PAGADO);
        corteRepository.save(corte);
        settleCutoffItems(corte.getIdCorte());

        if (cliente.getEstado() == ClientStatus.BLOQUEADO) {
            boolean hasRemainingOverdue = corteRepository
                    .findByClienteIdAndEstadoInOrderByFechaPagoAsc(
                            cliente.getIdCliente(), List.of(CutoffStatus.GENERADO, CutoffStatus.VENCIDO))
                    .stream()
                    .anyMatch(open -> effectiveDate.isAfter(open.getFechaPago()));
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
        auditDetails.put("interesCompAdicional", savedPago.getInteresCompAdicional());
        auditDetails.put("capital", savedPago.getCapital());
        auditDetails.put("codigoComprobante", savedPago.getCodigoComprobante());
        CondicionCrediticia agreedCond = cutoffOverdueCalculator.resolveForCutoff(corte, cond);
        auditDetails.put("condicionPactada", String.valueOf(agreedCond.getIdCondicion()));
        auditLogService.logCurrent("REGISTRAR_PAGO", "PAGO", savedPago.getIdPago(), auditDetails);

        return buildReceiptAndRefreshExposure(savedPago, corte.getIdCorte(), cliente, cond);
    }

    /**
     * Processes early settlement of either an unbilled single-payment purchase ({@code COMPRA})
     * or an upcoming cut-off statement ({@code CORTE}) before its scheduled payment due date.
     *
     * @param request early settlement request payload
     * @return official HTTP 201 settlement receipt with updated available credit
     */
    @Transactional
    public PaymentReceiptResponse earlySettle(EarlySettlementRequest request) {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        LocalDate effectiveDate = request.paymentDate() != null ? request.paymentDate() : LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);

        if (request.targetType() == EarlySettlementTargetType.COMPRA) {
            return earlySettleCompra(request, principal, effectiveDate, now);
        }
        return earlySettleCorte(request, principal, effectiveDate, now);
    }

    private PaymentReceiptResponse earlySettleCompra(
            EarlySettlementRequest request,
            AuthenticatedPrincipal principal,
            LocalDate effectiveDate,
            LocalDateTime now) {
        Compra compra = compraRepository.findById(request.targetId())
                .orElseThrow(() -> new ResourceNotFoundException("Compra no encontrada."));
        Cliente cliente = compra.getCliente();
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        if (compra.getModalidad() != PurchaseModality.PAGO_UNICO) {
            throw new BusinessRuleViolationException(
                    "EARLY_SETTLEMENT_NOT_ELIGIBLE",
                    "Solo las compras bajo modalidad de pago único son elegibles para liquidación anticipada.");
        }
        if (compra.getEstado() != PurchaseStatus.REGISTRADA) {
            throw new BusinessRuleViolationException(
                    "PURCHASE_ALREADY_SETTLED",
                    "La compra seleccionada no está vigente para liquidación.");
        }
        if (itemCorteRepository.existsByCompraId(compra.getIdCompra())
                || pagoRepository.existsByCompraId(compra.getIdCompra())) {
            throw new BusinessRuleViolationException(
                    "PURCHASE_ALREADY_BILLED",
                    "La compra ya fue facturada en una lista de corte.");
        }

        LocalDate purchaseDate = compra.getFechaHora().toLocalDate();
        if (effectiveDate.isBefore(purchaseDate)) {
            throw invalidPaymentDateException(effectiveDate, purchaseDate);
        }

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        int elapsedDays = CommercialCalendar.daysBetween(purchaseDate, effectiveDate);
        BigDecimal capital = compra.getTotalCredito().setScale(2, RoundingMode.HALF_UP);
        BigDecimal accruedInterest = financialEngine.calculateSinglePaymentInterest(
                capital,
                cutoffOverdueCalculator.resolveForPurchase(compra, cond).toCompensatoryInterestRate(),
                elapsedDays);
        BigDecimal totalDue = capital.add(accruedInterest).setScale(2, RoundingMode.HALF_UP);

        PaymentAllocationResult allocation;
        try {
            allocation = paymentAllocationService.allocateEarlySettlement(
                    capital, accruedInterest, request.amountReceived(),
                    request.paymentMethod(), request.operationNumber());
        } catch (BusinessRuleViolationException ex) {
            throw translateAllocationError(ex, totalDue, cond, request.paymentMethod());
        }

        String receiptCode = formatReceiptCode(pagoRepository.nextFolioSequence());
        Pago pago = Pago.forDirectPurchase(
                compra.getIdCompra(),
                principal.userId(),
                now,
                allocation.totalPaid(),
                allocation.compensatoryInterestAllocated(),
                allocation.capitalAllocated(),
                allocation.paymentMethod(),
                allocation.operationNumber(),
                receiptCode);
        Pago savedPago = pagoRepository.save(pago);

        compra.setEstado(PurchaseStatus.CANCELADA);
        compraRepository.save(compra);

        logEarlySettlementAudit(cliente, savedPago, EarlySettlementTargetType.COMPRA, compra.getIdCompra());
        return buildReceiptAndRefreshExposure(savedPago, null, cliente, cond);
    }

    private PaymentReceiptResponse earlySettleCorte(
            EarlySettlementRequest request,
            AuthenticatedPrincipal principal,
            LocalDate effectiveDate,
            LocalDateTime now) {
        Corte corte = corteRepository.findById(request.targetId())
                .orElseThrow(() -> new ResourceNotFoundException("Lista de pago al corte no encontrada."));
        Cliente cliente = clienteRepository.findById(corte.getClienteId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente asociado al corte no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        if (corte.getEstado() == CutoffStatus.PAGADO) {
            throw new BusinessRuleViolationException(
                    "CUTOFF_ALREADY_PAID",
                    "Esta lista de pago al corte ya fue cancelada anteriormente.");
        }
        if (corte.getEstado() != CutoffStatus.GENERADO || !corte.getFechaPago().isAfter(effectiveDate)) {
            throw new BusinessRuleViolationException(
                    "EARLY_SETTLEMENT_NOT_ELIGIBLE",
                    "Solo las listas vigentes antes de su fecha de pago son elegibles para pago anticipado.");
        }

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        EarlySettlementCortePlan plan = computeEarlySettlementCortePlan(corte, cond, effectiveDate);
        BigDecimal totalDue = plan.capital().add(plan.accruedInterest()).setScale(2, RoundingMode.HALF_UP);

        PaymentAllocationResult allocation;
        try {
            allocation = paymentAllocationService.allocateEarlySettlement(
                    plan.capital(), plan.accruedInterest(), request.amountReceived(),
                    request.paymentMethod(), request.operationNumber());
        } catch (BusinessRuleViolationException ex) {
            throw translateAllocationError(ex, totalDue, cond, request.paymentMethod());
        }

        String receiptCode = formatReceiptCode(pagoRepository.nextFolioSequence());
        Pago pago = new Pago(
                corte,
                principal.userId(),
                now,
                allocation.totalPaid(),
                ZERO_MONEY,
                allocation.compensatoryInterestAllocated(),
                ZERO_MONEY,
                allocation.capitalAllocated(),
                allocation.paymentMethod(),
                allocation.operationNumber(),
                receiptCode);
        Pago savedPago = pagoRepository.save(pago);

        corte.setEstado(CutoffStatus.PAGADO);
        corteRepository.save(corte);
        settleCutoffItems(corte.getIdCorte());

        logEarlySettlementAudit(cliente, savedPago, EarlySettlementTargetType.CORTE, corte.getIdCorte());
        return buildReceiptAndRefreshExposure(savedPago, corte.getIdCorte(), cliente, cond);
    }

    private List<EarlySettlementOptionDto> buildEarlySettlementOptions(
            UUID clientId,
            CondicionCrediticia cond,
            List<Corte> upcomingCutoffs,
            LocalDate effectiveDate) {
        List<EarlySettlementOptionDto> options = new ArrayList<>();

        List<Compra> unbilledSingles = compraRepository.findUnbilledPurchases(
                clientId, PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA);
        List<Compra> chronologicalSingles = new ArrayList<>(unbilledSingles);
        chronologicalSingles.sort(Comparator.comparing(Compra::getFechaHora));

        for (Compra compra : chronologicalSingles) {
            LocalDate purchaseDate = compra.getFechaHora().toLocalDate();
            if (effectiveDate.isBefore(purchaseDate)) {
                throw invalidPaymentDateException(effectiveDate, purchaseDate);
            }
            CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForPurchase(compra, cond);
            InterestRate compRate = agreed.toCompensatoryInterestRate();
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    compra.getFechaHora(),
                    agreed.getDiaCorte(),
                    agreed.getHoraCorte(),
                    agreed.getDiaPago());
            LocalDate scheduledDueDate = cycle.paymentDate();
            int elapsedDays = CommercialCalendar.daysBetween(purchaseDate, effectiveDate);
            int scheduledDays = CommercialCalendar.daysBetween(purchaseDate, scheduledDueDate);
            BigDecimal capital = compra.getTotalCredito().setScale(2, RoundingMode.HALF_UP);
            BigDecimal accruedInterest = financialEngine.calculateSinglePaymentInterest(
                    capital, compRate, elapsedDays);
            BigDecimal scheduledInterest = financialEngine.calculateSinglePaymentInterest(
                    capital, compRate, scheduledDays);
            BigDecimal savings = scheduledInterest.subtract(accruedInterest).max(ZERO_MONEY)
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal totalToPayToday = capital.add(accruedInterest).setScale(2, RoundingMode.HALF_UP);

            options.add(new EarlySettlementOptionDto(
                    EarlySettlementTargetType.COMPRA,
                    compra.getIdCompra(),
                    compra.getCodigoTicket(),
                    compra.getDescripcionResumen(),
                    purchaseDate,
                    scheduledDueDate,
                    elapsedDays,
                    scheduledDays,
                    capital,
                    accruedInterest,
                    scheduledInterest,
                    savings,
                    totalToPayToday));
        }

        for (Corte corte : upcomingCutoffs) {
            if (corte.getEstado() != CutoffStatus.GENERADO) {
                continue;
            }
            EarlySettlementCortePlan plan = computeEarlySettlementCortePlan(corte, cond, effectiveDate);
            BigDecimal totalToPayToday = plan.capital().add(plan.accruedInterest())
                    .setScale(2, RoundingMode.HALF_UP);
            BigDecimal savings = plan.scheduledInterest().subtract(plan.accruedInterest()).max(ZERO_MONEY)
                    .setScale(2, RoundingMode.HALF_UP);

            options.add(new EarlySettlementOptionDto(
                    EarlySettlementTargetType.CORTE,
                    corte.getIdCorte(),
                    plan.ticketCode(),
                    plan.description(),
                    plan.purchaseDate(),
                    corte.getFechaPago(),
                    plan.elapsedDays(),
                    plan.scheduledDays(),
                    plan.capital(),
                    plan.accruedInterest(),
                    plan.scheduledInterest(),
                    savings,
                    totalToPayToday));
        }

        return options;
    }

    private EarlySettlementCortePlan computeEarlySettlementCortePlan(
            Corte corte,
            CondicionCrediticia cond,
            LocalDate effectiveDate) {
        CondicionCrediticia cutoffCond = cutoffOverdueCalculator.resolveForCutoff(corte, cond);
        List<ItemCorte> items = corte.getIdCorte() == null
                ? List.of()
                : itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(corte.getIdCorte());

        BigDecimal capital = corte.getCapitalExigible().setScale(2, RoundingMode.HALF_UP);
        BigDecimal scheduledInterest = corte.getInteresCompensatorio().setScale(2, RoundingMode.HALF_UP);
        if (items.isEmpty()) {
            LocalDate fallbackStart = corte.getFechaHoraCorte().toLocalDate();
            if (effectiveDate.isBefore(fallbackStart)) {
                throw invalidPaymentDateException(effectiveDate, fallbackStart);
            }
            int elapsedDays = CommercialCalendar.daysBetween(fallbackStart, effectiveDate);
            int scheduledDays = CommercialCalendar.daysBetween(fallbackStart, corte.getFechaPago());
            return new EarlySettlementCortePlan(
                    "CORTE-" + fallbackStart,
                    "Lista al corte " + fallbackStart,
                    fallbackStart,
                    elapsedDays,
                    scheduledDays,
                    capital,
                    scheduledInterest,
                    scheduledInterest);
        }

        BigDecimal accruedInterest = ZERO_MONEY;
        LocalDate earliestPurchaseDate = null;
        String singleTicket = null;
        String singleDesc = null;

        for (ItemCorte item : items) {
            if (item.getTipoItem() == CutoffItemType.COMPRA && item.getCompraId() != null) {
                Compra compra = compraRepository.findById(item.getCompraId()).orElse(null);
                LocalDate purchaseDate = compra != null && compra.getFechaHora() != null
                        ? compra.getFechaHora().toLocalDate()
                        : corte.getFechaHoraCorte().toLocalDate();
                if (effectiveDate.isBefore(purchaseDate)) {
                    throw invalidPaymentDateException(effectiveDate, purchaseDate);
                }
                int elapsed = CommercialCalendar.daysBetween(purchaseDate, effectiveDate);
                BigDecimal recalculated = financialEngine.calculateSinglePaymentInterest(
                        item.getCapital(),
                        cutoffOverdueCalculator.resolveForPurchase(compra, cutoffCond).toCompensatoryInterestRate(),
                        elapsed);
                accruedInterest = accruedInterest.add(recalculated).setScale(2, RoundingMode.HALF_UP);
                earliestPurchaseDate = earliest(earliestPurchaseDate, purchaseDate);
                if (compra != null) {
                    singleTicket = compra.getCodigoTicket();
                    singleDesc = compra.getDescripcionResumen();
                }
            } else {
                Cuota cuota = item.getCuotaId() != null
                        ? cuotaRepository.findById(item.getCuotaId()).orElse(null)
                        : null;
                Financiamiento fin = cuota != null ? cuota.getFinanciamiento() : null;
                Compra parentCompra = fin != null ? fin.getCompra() : null;
                LocalDate purchaseDate = parentCompra != null && parentCompra.getFechaHora() != null
                        ? parentCompra.getFechaHora().toLocalDate()
                        : corte.getFechaHoraCorte().toLocalDate();
                if (effectiveDate.isBefore(purchaseDate)) {
                    throw invalidPaymentDateException(effectiveDate, purchaseDate);
                }
                accruedInterest = accruedInterest.add(item.getInteres()).setScale(2, RoundingMode.HALF_UP);
                earliestPurchaseDate = earliest(earliestPurchaseDate, purchaseDate);
                if (parentCompra != null) {
                    singleTicket = parentCompra.getCodigoTicket();
                    singleDesc = parentCompra.getDescripcionResumen();
                }
            }
        }

        LocalDate startDate = earliestPurchaseDate != null
                ? earliestPurchaseDate
                : corte.getFechaHoraCorte().toLocalDate();
        int elapsedDays = CommercialCalendar.daysBetween(startDate, effectiveDate);
        int scheduledDays = CommercialCalendar.daysBetween(startDate, corte.getFechaPago());
        String ticketCode = items.size() == 1 && singleTicket != null
                ? singleTicket
                : "CORTE-" + corte.getFechaHoraCorte().toLocalDate();
        String description = items.size() == 1 && singleDesc != null
                ? singleDesc
                : "Lista al corte (" + items.size() + " obligaciones)";

        return new EarlySettlementCortePlan(
                ticketCode,
                description,
                startDate,
                elapsedDays,
                scheduledDays,
                capital,
                accruedInterest,
                scheduledInterest);
    }

    private LocalDate earliest(LocalDate current, LocalDate candidate) {
        if (candidate == null) {
            return current;
        }
        return (current == null || candidate.isBefore(current)) ? candidate : current;
    }

    private void settleCutoffItems(UUID cutoffId) {
        List<ItemCorte> items = itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId);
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
    }

    private void logEarlySettlementAudit(
            Cliente cliente,
            Pago savedPago,
            EarlySettlementTargetType targetType,
            UUID targetId) {
        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("cliente", cliente.getCodigoCliente());
        auditDetails.put("tipoObjetivo", targetType.name());
        auditDetails.put("objetivoId", targetId.toString());
        auditDetails.put("montoTotal", savedPago.getMontoTotal());
        auditDetails.put("medioPago", savedPago.getMedioPago().name());
        auditDetails.put("interesCompensatorio", savedPago.getInteresCompensatorio());
        auditDetails.put("capital", savedPago.getCapital());
        auditDetails.put("codigoComprobante", savedPago.getCodigoComprobante());
        auditLogService.logCurrent("PAGO_ANTICIPADO", "PAGO", savedPago.getIdPago(), auditDetails);
    }

    private PaymentReceiptResponse buildReceiptAndRefreshExposure(
            Pago savedPago,
            UUID cutOffId,
            Cliente cliente,
            CondicionCrediticia cond) {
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
                cutOffId,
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

    private BusinessRuleViolationException invalidPaymentDateException(
            LocalDate paymentDate,
            LocalDate earliestPurchaseDate) {
        return new BusinessRuleViolationException(
                "INVALID_PAYMENT_DATE",
                "La fecha de pago (" + paymentDate + ") no puede ser anterior a la fecha de compra ("
                        + earliestPurchaseDate + ").");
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
            com.credi.billing.domain.model.PaymentMethod method) {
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
                    "Debe ingresar el número de operación para pagos con " + method + ".");
            case "CUTOFF_ALREADY_PAID" -> new BusinessRuleViolationException(
                    "CUTOFF_ALREADY_PAID",
                    "Esta lista de pago al corte ya fue cancelada anteriormente.");
            default -> original;
        };
    }

    private record EarlySettlementCortePlan(
            String ticketCode,
            String description,
            LocalDate purchaseDate,
            int elapsedDays,
            int scheduledDays,
            BigDecimal capital,
            BigDecimal accruedInterest,
            BigDecimal scheduledInterest) {
    }
}
