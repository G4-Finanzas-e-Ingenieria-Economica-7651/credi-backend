package com.credi.billing.application;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.dto.CutoffClientEntryResponse;
import com.credi.billing.application.dto.CutoffDetailResponse;
import com.credi.billing.application.dto.CutoffLineItemResponse;
import com.credi.billing.application.dto.CutoffOverviewResponse;
import com.credi.billing.application.dto.GenerateCutoffsRequest;
import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffItemType;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.ItemCorte;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.credit.application.ClientBalanceService;
import com.credi.credit.application.CutoffOverdueCalculator;
import com.credi.credit.application.dto.ClientHealthStatus;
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
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.Tienda;
import com.credi.store.domain.repository.TiendaRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service managing billing cycle cut-off list generation, cycle overviews,
 * and itemized cut-off payment statements with separate moratory interest calculation.
 */
@Service
public class CutOffService {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final DateTimeFormatter ES_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the billing cut-off service with a default overdue calculator.
     *
     * @param clienteRepository customer repository
     * @param compraRepository credit purchase repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository statement line item repository
     * @param pagoRepository payment repository
     * @param tiendaRepository store repository
     * @param clientBalanceService shared exposure helper
     * @param financialEngine pure domain financial engine
     * @param auditLogService sanitized audit service
     * @param clock deterministic application clock
     */
    public CutOffService(
            ClienteRepository clienteRepository,
            CompraRepository compraRepository,
            CuotaRepository cuotaRepository,
            CorteRepository corteRepository,
            ItemCorteRepository itemCorteRepository,
            PagoRepository pagoRepository,
            TiendaRepository tiendaRepository,
            ClientBalanceService clientBalanceService,
            FinancialEngine financialEngine,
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
                auditLogService,
                clock);
    }

    /**
     * Constructs the billing cut-off service.
     *
     * @param clienteRepository customer repository
     * @param compraRepository credit purchase repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository statement line item repository
     * @param pagoRepository payment repository
     * @param tiendaRepository store repository
     * @param clientBalanceService shared exposure helper
     * @param financialEngine pure domain financial engine
     * @param cutoffOverdueCalculator shared overdue compensatory and mora evaluator
     * @param auditLogService sanitized audit service
     * @param clock deterministic application clock
     */
    @Autowired
    public CutOffService(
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
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Returns the store's billing cut-off overview for the selected or latest cycle date.
     *
     * @param cycleDateParam optional cycle date filter ({@code YYYY-MM-DD} or ISO timestamp)
     * @return cycle overview with generated client statements and aggregate receivables
     */
    @Transactional(readOnly = true)
    public CutoffOverviewResponse getCutoffs(String cycleDateParam) {
        UUID storeId = TenantContext.requireStoreId(null);
        List<Cliente> clients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId);
        if (clients.isEmpty()) {
            LocalDate today = LocalDate.now(clock);
            return new CutoffOverviewResponse(
                    today.atTime(23, 59), today, List.of(), 0, ZERO_MONEY, CurrencyCode.PEN, List.of());
        }

        Map<UUID, Cliente> clientsById = new HashMap<>();
        List<UUID> clientIds = new ArrayList<>(clients.size());
        for (Cliente client : clients) {
            clientsById.put(client.getIdCliente(), client);
            clientIds.add(client.getIdCliente());
        }

        LocalDateTime nowTs = LocalDateTime.now(clock);
        LocalDate today = nowTs.toLocalDate();
        LocalDate requestedDate = (cycleDateParam != null && !cycleDateParam.isBlank())
                ? parseDate(cycleDateParam)
                : null;
        List<Corte> storeCortes = corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(clientIds);

        Map<UUID, CondicionCrediticia> activeConditionsByClient = new HashMap<>();
        List<String> availableCycles = buildAvailableCycles(
                clients, storeCortes, nowTs, activeConditionsByClient);

        LocalDate selectedDate = resolveSelectedCycleDate(
                requestedDate, availableCycles, today);

        List<Corte> cycleCortes = storeCortes.stream()
                .filter(c -> c.getFechaHoraCorte().toLocalDate().equals(selectedDate))
                .sorted(Comparator.comparing((Corte c) -> clientsById.get(c.getClienteId()).getCodigoCliente())
                        .thenComparing(c -> c.getSecuencia() != null ? c.getSecuencia() : (short) 1))
                .toList();

        List<CutoffClientEntryResponse> entries = new ArrayList<>(cycleCortes.size());
        BigDecimal totalReceivable = ZERO_MONEY;
        CurrencyCode currency = CurrencyCode.PEN;

        for (Corte corte : cycleCortes) {
            Cliente cliente = clientsById.get(corte.getClienteId());
            CondicionCrediticia cond = activeConditionsByClient.computeIfAbsent(
                    cliente.getIdCliente(),
                    clientBalanceService::requireActiveCondition);
            currency = cond.getMoneda();
            ClientBalanceService.ClientExposureSnapshot exposure =
                    clientBalanceService.computeExposure(cliente, cond);

            CutoffStatus effectiveStatus = resolveEffectiveStatus(corte, today);
            BigDecimal totalDue;
            if (effectiveStatus == CutoffStatus.PAGADO) {
                totalDue = pagoRepository.findByCorteIdCorte(corte.getIdCorte())
                        .map(Pago::getMontoTotal)
                        .orElse(corte.getTotalCorte());
            } else {
                CutoffOverdueCalculator.CutoffOverdueEvaluation eval =
                        cutoffOverdueCalculator.evaluate(corte, cond, today);
                totalDue = eval.totalDue();
                totalReceivable = totalReceivable.add(totalDue).setScale(2, RoundingMode.HALF_UP);
            }

            String displayStatus = (cliente.getEstado() == ClientStatus.BLOQUEADO
                    && effectiveStatus != CutoffStatus.PAGADO)
                    ? "BLOQUEADO"
                    : effectiveStatus.name();

            ClientHealthStatus healthStatus = exposure.healthStatus();
            entries.add(new CutoffClientEntryResponse(
                    corte.getIdCorte(),
                    cliente.getIdCliente(),
                    cliente.getCodigoCliente(),
                    cliente.getNombreCompleto(),
                    healthStatus,
                    corte.getFechaPago(),
                    totalDue,
                    displayStatus));
        }

        LocalDateTime cycleDateTime = cycleCortes.isEmpty()
                ? selectedDate.atTime(23, 59)
                : cycleCortes.get(0).getFechaHoraCorte();
        LocalDate paymentDueDate = cycleCortes.isEmpty()
                ? selectedDate
                : cycleCortes.stream().map(Corte::getFechaPago).min(Comparator.naturalOrder()).orElse(selectedDate);

        return new CutoffOverviewResponse(
                cycleDateTime,
                paymentDueDate,
                availableCycles,
                entries.size(),
                totalReceivable,
                currency,
                entries);
    }

    /**
     * Generates idempotent cut-off statements for store clients having unbilled eligible
     * single-payment purchases or due installments on the resolved billing cycle.
     *
     * @param request optional reference or cycle date override
     * @return refreshed cut-off overview for the generated or latest cycle
     */
    @Transactional
    public CutoffOverviewResponse generateCutoffs(GenerateCutoffsRequest request) {
        return generateCutoffsInternal(request, null);
    }

    /**
     * Generates or refreshes the statement of a single client for an already closed cycle, used when a late
     * offline purchase lands in a billed cycle.
     *
     * @param clientId client UUID
     * @param cycleDate closed cycle date
     */
    @Transactional
    public void generateForClient(UUID clientId, LocalDate cycleDate) {
        generateCutoffsInternal(new GenerateCutoffsRequest(cycleDate.toString(), null), clientId);
    }

    private CutoffOverviewResponse generateCutoffsInternal(GenerateCutoffsRequest request, UUID onlyClientId) {
        UUID storeId = TenantContext.requireStoreId(null);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        boolean hasCycleDate = request != null
                && request.cycleDate() != null
                && !request.cycleDate().isBlank();
        boolean hasReferenceDate = request != null
                && request.referenceDate() != null
                && !request.referenceDate().isBlank();
        boolean hasExplicitCycle = hasCycleDate || hasReferenceDate;
        LocalDate refDate = resolveReferenceDate(request, today);
        LocalDate targetCycleDate = hasCycleDate ? parseDate(request.cycleDate()) : null;
        if (targetCycleDate != null && targetCycleDate.isAfter(today)) {
            throw futureCutoffException(targetCycleDate);
        }

        List<Cliente> clients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId);
        List<UUID> clientIds = clients.stream().map(Cliente::getIdCliente).toList();
        if (!clientIds.isEmpty()) {
            List<Corte> existingCortes = corteRepository.findByClienteIdInOrderByFechaHoraCorteDesc(clientIds);
            for (Corte c : existingCortes) {
                if (c.getEstado() == CutoffStatus.GENERADO && today.isAfter(c.getFechaPago())) {
                    c.setEstado(CutoffStatus.VENCIDO);
                    corteRepository.save(c);
                }
            }
        }

        LocalDate latestTargetCycleDate = null;
        LocalDate firstResolvedCycleDate = null;

        for (Cliente cliente : clients) {
            if (cliente.getEstado() == ClientStatus.INACTIVO
                    || (onlyClientId != null && !onlyClientId.equals(cliente.getIdCliente()))) {
                continue;
            }
            CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
            LocalDateTime cycleCutOff;
            if (targetCycleDate != null) {
                if (!resolveCycleCutoffTimestamp(targetCycleDate, cond).toLocalDate().equals(targetCycleDate)) {
                    continue;
                }
                cycleCutOff = targetCycleDate.atTime(cond.getHoraCorte());
            } else if (hasReferenceDate) {
                cycleCutOff = resolveCycleCutoffTimestamp(refDate, cond);
            } else {
                cycleCutOff = resolveLatestClosedCutoffTimestamp(now, cond);
            }
            if (cycleCutOff.isAfter(now)) {
                throw futureCutoffException(cycleCutOff.toLocalDate());
            }
            if (firstResolvedCycleDate == null) {
                firstResolvedCycleDate = cycleCutOff.toLocalDate();
            }

            List<Corte> existingCycleCortes = corteRepository
                    .findByClienteIdAndFechaHoraCorteOrderBySecuenciaAsc(cliente.getIdCliente(), cycleCutOff);
            Optional<Corte> openCorteOpt = existingCycleCortes.stream()
                    .filter(c -> c.getEstado() == CutoffStatus.GENERADO || c.getEstado() == CutoffStatus.VENCIDO)
                    .findFirst();

            LocalDate cycleDueDate = openCorteOpt
                    .map(Corte::getFechaPago)
                    .orElseGet(() -> resolveCycleDueDate(cycleCutOff.toLocalDate(), cond));

            Set<UUID> billedCompraIds = itemCorteRepository.findBilledCompraIdsByClienteId(cliente.getIdCliente());
            List<Compra> eligibleSingles = compraRepository
                    .findByClienteIdClienteAndModalidadAndEstadoAndFechaHoraLessThanEqualOrderByFechaHoraAsc(
                            cliente.getIdCliente(),
                            PurchaseModality.PAGO_UNICO,
                            PurchaseStatus.REGISTRADA,
                            cycleCutOff)
                    .stream()
                    .filter(c -> !billedCompraIds.contains(c.getIdCompra()))
                    .toList();

            Set<UUID> billedCuotaIds = itemCorteRepository.findBilledCuotaIdsByClienteId(cliente.getIdCliente());
            List<Cuota> eligibleCuotas = cuotaRepository
                    .findEligibleForCutoff(cliente.getIdCliente(), InstallmentStatus.PENDIENTE, cycleDueDate)
                    .stream()
                    .filter(q -> !billedCuotaIds.contains(q.getIdCuota()))
                    .filter(q -> q.getFinanciamiento().getCompra().getEstado() == PurchaseStatus.REGISTRADA)
                    .toList();

            if (eligibleSingles.isEmpty() && eligibleCuotas.isEmpty()) {
                continue;
            }

            List<PendingLine> pendingLines = new ArrayList<>();
            BigDecimal capitalExigible = ZERO_MONEY;
            BigDecimal interesCompensatorio = ZERO_MONEY;

            for (Compra single : eligibleSingles) {
                int elapsedDays = CommercialCalendar.daysBetween(single.getFechaHora().toLocalDate(), cycleDueDate);
                BigDecimal interest = financialEngine.calculateSinglePaymentInterest(
                        single.getTotalCredito(),
                        cutoffOverdueCalculator.resolveForPurchase(single, cond).toCompensatoryInterestRate(),
                        elapsedDays);
                BigDecimal principal = single.getTotalCredito().setScale(2, RoundingMode.HALF_UP);
                BigDecimal total = principal.add(interest).setScale(2, RoundingMode.HALF_UP);
                capitalExigible = capitalExigible.add(principal).setScale(2, RoundingMode.HALF_UP);
                interesCompensatorio = interesCompensatorio.add(interest).setScale(2, RoundingMode.HALF_UP);
                pendingLines.add(new PendingLine(
                        single.getIdCompra(), null, CutoffItemType.COMPRA, principal, interest, total));
            }

            for (Cuota cuota : eligibleCuotas) {
                BigDecimal principal = cuota.getCapital().setScale(2, RoundingMode.HALF_UP);
                BigDecimal interest = cuota.getInteres().setScale(2, RoundingMode.HALF_UP);
                BigDecimal total = cuota.getImporte().setScale(2, RoundingMode.HALF_UP);
                capitalExigible = capitalExigible.add(principal).setScale(2, RoundingMode.HALF_UP);
                interesCompensatorio = interesCompensatorio.add(interest).setScale(2, RoundingMode.HALF_UP);
                pendingLines.add(new PendingLine(
                        null, cuota.getIdCuota(), CutoffItemType.CUOTA, principal, interest, total));
                cuota.setEstado(InstallmentStatus.EXIGIBLE);
                cuotaRepository.save(cuota);
            }

            Corte savedCorte;
            String auditAction;
            if (openCorteOpt.isPresent()) {
                Corte existingCorte = openCorteOpt.get();
                existingCorte.addUnbilledItems(capitalExigible, interesCompensatorio);
                if (existingCorte.getCondicionId() == null) {
                    existingCorte.setCondicionId(cond.getIdCondicion());
                }
                savedCorte = corteRepository.save(existingCorte);
                auditAction = "ACTUALIZAR_CORTE";
            } else {
                // Allocate sequence + 1 when earlier statements for this cycle are already PAGADO.
                short nextSecuencia = (short) (existingCycleCortes.stream()
                        .mapToInt(c -> c.getSecuencia() != null ? c.getSecuencia() : 1)
                        .max()
                        .orElse(0) + 1);
                BigDecimal totalCorte = capitalExigible.add(interesCompensatorio).setScale(2, RoundingMode.HALF_UP);
                CutoffStatus initialStatus = today.isAfter(cycleDueDate)
                        ? CutoffStatus.VENCIDO
                        : CutoffStatus.GENERADO;
                Corte corte = new Corte(
                        cliente.getIdCliente(),
                        cycleCutOff,
                        cycleDueDate,
                        capitalExigible,
                        interesCompensatorio,
                        totalCorte,
                        initialStatus,
                        nextSecuencia);
                corte.setCondicionId(cond.getIdCondicion());
                savedCorte = corteRepository.save(corte);
                auditAction = "GENERAR_CORTE";
            }

            for (PendingLine line : pendingLines) {
                ItemCorte item = new ItemCorte(
                        savedCorte,
                        line.compraId(),
                        line.cuotaId(),
                        line.type(),
                        line.principal(),
                        line.interest(),
                        line.total());
                itemCorteRepository.save(item);
            }

            clientBalanceService.invalidateExposureCache(cliente.getIdCliente());
            auditLogService.logCurrent(
                    auditAction,
                    "CORTE",
                    savedCorte.getIdCorte(),
                    Map.of(
                            "cliente", cliente.getCodigoCliente(),
                            "fechaCorte", cycleCutOff.toString(),
                            "secuencia", savedCorte.getSecuencia(),
                            "totalCorte", savedCorte.getTotalCorte()));

            if (latestTargetCycleDate == null || cycleCutOff.toLocalDate().isAfter(latestTargetCycleDate)) {
                latestTargetCycleDate = cycleCutOff.toLocalDate();
            }
        }

        LocalDate targetDate = targetCycleDate != null
                ? targetCycleDate
                : (latestTargetCycleDate != null
                        ? latestTargetCycleDate
                        : (firstResolvedCycleDate != null ? firstResolvedCycleDate : refDate));
        String returnCycleParam = hasExplicitCycle
                ? targetDate.toString()
                : (latestTargetCycleDate != null ? latestTargetCycleDate.toString() : null);
        return getCutoffs(returnCycleParam);
    }

    /**
     * Returns the complete itemized detail of a cut-off statement including separate moratory interest.
     *
     * @param cutoffId cut-off statement UUID
     * @return itemized cut-off detail DTO
     * @throws ResourceNotFoundException if the cut-off statement does not exist
     */
    @Transactional(readOnly = true)
    public CutoffDetailResponse getCutoffDetail(UUID cutoffId) {
        Corte corte = corteRepository.findById(cutoffId)
                .orElseThrow(() -> new ResourceNotFoundException("Lista de pago al corte no encontrada."));
        Cliente cliente = clienteRepository.findById(corte.getClienteId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente asociado al corte no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        String storeName = tiendaRepository.findById(cliente.getStoreId())
                .map(Tienda::getNombreComercial)
                .orElse("Tienda Credi");

        List<ItemCorte> rawItems = itemCorteRepository.findByCorteIdCorteOrderByTipoItemAsc(cutoffId);
        List<CutoffLineItemResponse> lineItems = new ArrayList<>(rawItems.size());

        for (ItemCorte item : rawItems) {
            if (item.getTipoItem() == CutoffItemType.COMPRA && item.getCompraId() != null) {
                Compra compra = compraRepository.findById(item.getCompraId())
                        .orElseThrow(() -> new ResourceNotFoundException("Compra asociada al corte no encontrada."));
                int elapsedDays = CommercialCalendar.daysBetween(
                        compra.getFechaHora().toLocalDate(), corte.getFechaPago());
                lineItems.add(new CutoffLineItemResponse(
                        compra.getFechaHora(),
                        compra.getCodigoTicket(),
                        compra.getDescripcionResumen(),
                        "Pago único · " + elapsedDays + " días",
                        item.getCapital(),
                        item.getInteres(),
                        item.getTotal(),
                        elapsedDays));
            } else if (item.getTipoItem() == CutoffItemType.CUOTA && item.getCuotaId() != null) {
                Cuota cuota = cuotaRepository.findById(item.getCuotaId())
                        .orElseThrow(() -> new ResourceNotFoundException("Cuota asociada al corte no encontrada."));
                Financiamiento fin = cuota.getFinanciamiento();
                Compra compra = fin.getCompra();
                lineItems.add(new CutoffLineItemResponse(
                        compra.getFechaHora(),
                        compra.getCodigoTicket(),
                        compra.getDescripcionResumen(),
                        "Cuota " + cuota.getNumeroCuota() + " de " + fin.getNumeroCuotas(),
                        item.getCapital(),
                        item.getInteres(),
                        item.getTotal(),
                        null));
            }
        }

        lineItems.sort(Comparator.comparing(CutoffLineItemResponse::purchaseDate)
                .thenComparing(CutoffLineItemResponse::ticketCode));

        LocalDate today = LocalDate.now(clock);
        CutoffStatus effectiveStatus = resolveEffectiveStatus(corte, today);
        BigDecimal lateFeeInterest;
        BigDecimal overdueCompensatoryInterest;
        BigDecimal totalPayable;
        if (effectiveStatus == CutoffStatus.PAGADO) {
            Optional<Pago> pagoOpt = pagoRepository.findByCorteIdCorte(cutoffId);
            lateFeeInterest = pagoOpt.map(Pago::getInteresMoratorio).orElse(ZERO_MONEY);
            overdueCompensatoryInterest = pagoOpt.map(Pago::getInteresCompAdicional).orElse(ZERO_MONEY);
            totalPayable = pagoOpt.map(Pago::getMontoTotal).orElse(corte.getTotalCorte());
        } else {
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval =
                    cutoffOverdueCalculator.evaluate(corte, cond, today);
            lateFeeInterest = eval.moratoryInterest();
            overdueCompensatoryInterest = eval.overdueCompensatory();
            totalPayable = eval.totalDue();
        }

        CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForCutoff(corte, cond);
        return new CutoffDetailResponse(
                corte.getIdCorte(),
                storeName,
                cliente.getIdCliente(),
                cliente.getCodigoCliente(),
                cliente.getNombreCompleto(),
                cliente.getTelefono(),
                cond.getMoneda(),
                corte.getFechaHoraCorte(),
                corte.getFechaPago(),
                agreed.toCompensatoryInterestRate().toAnnualEffectiveRounded10(),
                agreed.toMoratoryInterestRate().toAnnualEffectiveRounded10(),
                lineItems,
                lateFeeInterest,
                totalPayable,
                effectiveStatus,
                overdueCompensatoryInterest);
    }

    private CutoffStatus resolveEffectiveStatus(Corte corte, LocalDate today) {
        if (corte.getEstado() == CutoffStatus.GENERADO && today.isAfter(corte.getFechaPago())) {
            return CutoffStatus.VENCIDO;
        }
        return corte.getEstado();
    }

    private List<String> buildAvailableCycles(
            List<Cliente> clients,
            List<Corte> storeCortes,
            LocalDateTime now,
            Map<UUID, CondicionCrediticia> activeConditionsByClient) {
        Set<LocalDate> cycleDateSet = new TreeSet<>(Comparator.reverseOrder());
        for (Corte corte : storeCortes) {
            if (!corte.getFechaHoraCorte().isAfter(now)) {
                cycleDateSet.add(corte.getFechaHoraCorte().toLocalDate());
            }
        }
        for (Cliente client : clients) {
            if (client.getEstado() == ClientStatus.INACTIVO) {
                continue;
            }
            CondicionCrediticia cond = clientBalanceService.requireActiveCondition(client.getIdCliente());
            if (cond == null) {
                continue;
            }
            activeConditionsByClient.put(client.getIdCliente(), cond);
            cycleDateSet.add(resolveLatestClosedCutoffTimestamp(now, cond).toLocalDate());
            addUnbilledCycleDates(client.getIdCliente(), cond, now, cycleDateSet);
        }
        return cycleDateSet.stream()
                .map(LocalDate::toString)
                .toList();
    }

    private void addUnbilledCycleDates(
            UUID clientId,
            CondicionCrediticia cond,
            LocalDateTime now,
            Set<LocalDate> cycleDateSet) {
        Set<UUID> billedCompraIds = itemCorteRepository.findBilledCompraIdsByClienteId(clientId);
        List<Compra> compras = compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId);
        for (Compra compra : compras) {
            if (compra.getModalidad() == PurchaseModality.PAGO_UNICO
                    && compra.getEstado() == PurchaseStatus.REGISTRADA
                    && !billedCompraIds.contains(compra.getIdCompra())) {
                CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForPurchase(compra, cond);
                CycleResolution resolution = CommercialCalendar.resolveCycleForPurchase(
                        compra.getFechaHora(),
                        agreed.getDiaCorte(),
                        agreed.getHoraCorte(),
                        agreed.getDiaPago());
                if (!resolution.cutOffDateTime().isAfter(now)) {
                    cycleDateSet.add(resolution.cutOffDateTime().toLocalDate());
                }
            }
        }

        Set<UUID> billedCuotaIds = itemCorteRepository.findBilledCuotaIdsByClienteId(clientId);
        List<Cuota> pendingCuotas = cuotaRepository
                .findByFinanciamientoCompraClienteIdClienteAndEstadoInOrderByFechaVencimientoAsc(
                        clientId,
                        List.of(InstallmentStatus.PENDIENTE));
        for (Cuota cuota : pendingCuotas) {
            if (!billedCuotaIds.contains(cuota.getIdCuota())
                    && cuota.getFinanciamiento() != null
                    && cuota.getFinanciamiento().getCompra() != null
                    && cuota.getFinanciamiento().getCompra().getEstado() == PurchaseStatus.REGISTRADA) {
                CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForPurchase(
                        cuota.getFinanciamiento().getCompra(), cond);
                LocalDate cycleDate = resolveCycleCutoffDateForDueDate(cuota.getFechaVencimiento(), agreed);
                if (!cycleDate.atTime(agreed.getHoraCorte()).isAfter(now)) {
                    cycleDateSet.add(cycleDate);
                }
            }
        }
    }

    private LocalDate resolveCycleCutoffDateForDueDate(LocalDate dueDate, CondicionCrediticia cond) {
        LocalDate candidateDueDate = CommercialCalendar.withClampedDay(dueDate, cond.getDiaPago());
        LocalDate effectiveDueDate = dueDate.isAfter(candidateDueDate)
                ? CommercialCalendar.withClampedDay(dueDate.plusMonths(1), cond.getDiaPago())
                : candidateDueDate;
        return cond.getDiaPago() <= cond.getDiaCorte()
                ? effectiveDueDate.minusMonths(1).withDayOfMonth(cond.getDiaCorte())
                : effectiveDueDate.withDayOfMonth(cond.getDiaCorte());
    }

    private LocalDate resolveSelectedCycleDate(
            LocalDate requestedDate,
            List<String> availableCycles,
            LocalDate fallbackDate) {
        if (requestedDate != null) {
            return requestedDate;
        }
        if (!availableCycles.isEmpty()) {
            return LocalDate.parse(availableCycles.get(0));
        }
        return fallbackDate;
    }

    private BusinessRuleViolationException futureCutoffException(LocalDate cycleDate) {
        return new BusinessRuleViolationException(
                "FUTURE_CUTOFF_NOT_ALLOWED",
                "El corte del " + cycleDate.format(ES_DATE_FORMAT) + " aún no se ha cumplido.");
    }

    private LocalDate resolveReferenceDate(GenerateCutoffsRequest request, LocalDate today) {
        if (request != null) {
            if (request.cycleDate() != null && !request.cycleDate().isBlank()) {
                return parseDate(request.cycleDate());
            }
            if (request.referenceDate() != null && !request.referenceDate().isBlank()) {
                return parseDate(request.referenceDate());
            }
        }
        return today;
    }

    private LocalDate parseDate(String raw) {
        String trimmed = raw.trim();
        try {
            return LocalDate.parse(trimmed.length() >= 10 ? trimmed.substring(0, 10) : trimmed);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Formato de fecha de ciclo inválido: " + raw, ex);
        }
    }

    private LocalDateTime resolveCycleCutoffTimestamp(LocalDate refDate, CondicionCrediticia cond) {
        LocalDateTime candidate = LocalDateTime.of(
                refDate.getYear(),
                refDate.getMonth(),
                cond.getDiaCorte(),
                cond.getHoraCorte().getHour(),
                cond.getHoraCorte().getMinute(),
                cond.getHoraCorte().getSecond());
        return refDate.getDayOfMonth() >= cond.getDiaCorte() ? candidate : candidate.minusMonths(1);
    }

    private LocalDateTime resolveLatestClosedCutoffTimestamp(LocalDateTime now, CondicionCrediticia cond) {
        LocalDateTime candidate = resolveCycleCutoffTimestamp(now.toLocalDate(), cond);
        return candidate.isAfter(now) ? candidate.minusMonths(1) : candidate;
    }

    private LocalDate resolveCycleDueDate(LocalDate cutoffDate, CondicionCrediticia cond) {
        LocalDate paymentMonth = cond.getDiaPago() <= cond.getDiaCorte()
                ? cutoffDate.plusMonths(1)
                : cutoffDate;
        LocalDate candidate = CommercialCalendar.withClampedDay(paymentMonth, cond.getDiaPago());
        return candidate.isBefore(cutoffDate)
                ? CommercialCalendar.withClampedDay(paymentMonth.plusMonths(1), cond.getDiaPago())
                : candidate;
    }

    private record PendingLine(
            UUID compraId,
            UUID cuotaId,
            CutoffItemType type,
            BigDecimal principal,
            BigDecimal interest,
            BigDecimal total) {
    }
}
