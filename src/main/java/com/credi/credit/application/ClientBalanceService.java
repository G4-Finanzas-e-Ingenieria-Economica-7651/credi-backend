package com.credi.credit.application;

import com.credi.billing.domain.model.Corte;
import com.credi.billing.domain.model.CutoffStatus;
import com.credi.billing.domain.model.Pago;
import com.credi.billing.domain.repository.CorteRepository;
import com.credi.billing.domain.repository.ItemCorteRepository;
import com.credi.billing.domain.repository.PagoRepository;
import com.credi.credit.application.dto.AccountPurchaseItemResponse;
import com.credi.credit.application.dto.ClientHealthStatus;
import com.credi.credit.application.dto.ClientPaymentRecordResponse;
import com.credi.credit.application.dto.ClientSummaryResponse;
import com.credi.credit.application.dto.CreditConditionDto;
import com.credi.credit.application.dto.InstallmentScheduleItemResponse;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CondicionCrediticiaRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.repository.FinanciamientoRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.domain.valueobject.InterestRate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Shared read-model helper computing live customer credit exposure, overdue status,
 * active condition conversions, and itemized purchase and payment views.
 */
@Service
public class ClientBalanceService {

    private static final int AUTO_BLOCK_OVERDUE_DAYS = 30;
    private static final int MAX_PURCHASES_PAGE_SIZE = 100;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final CondicionCrediticiaRepository condicionRepository;
    private final CompraRepository compraRepository;
    private final FinanciamientoRepository financiamientoRepository;
    private final CuotaRepository cuotaRepository;
    private final CorteRepository corteRepository;
    private final ItemCorteRepository itemCorteRepository;
    private final PagoRepository pagoRepository;
    private final FinancialEngine financialEngine;
    private final CutoffOverdueCalculator cutoffOverdueCalculator;
    private final ClientExposureCache exposureCache;
    private final Clock clock;

    /**
     * Constructs the client balance computation service with an isolated in-memory exposure cache.
     *
     * @param condicionRepository active credit condition repository
     * @param compraRepository credit purchase repository
     * @param financiamientoRepository installment financing repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository billed statement item repository
     * @param pagoRepository payment receipt repository
     * @param financialEngine pure domain financial engine
     * @param clock deterministic application clock
     */
    public ClientBalanceService(
            CondicionCrediticiaRepository condicionRepository,
            CompraRepository compraRepository,
            FinanciamientoRepository financiamientoRepository,
            CuotaRepository cuotaRepository,
            CorteRepository corteRepository,
            ItemCorteRepository itemCorteRepository,
            PagoRepository pagoRepository,
            FinancialEngine financialEngine,
            Clock clock) {
        this(
                condicionRepository,
                compraRepository,
                financiamientoRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                financialEngine,
                new ClientExposureCache(),
                clock);
    }

    /**
     * Constructs the client balance computation service with a shared {@link ClientExposureCache}.
     *
     * @param condicionRepository active credit condition repository
     * @param compraRepository credit purchase repository
     * @param financiamientoRepository installment financing repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository billed statement item repository
     * @param pagoRepository payment receipt repository
     * @param financialEngine pure domain financial engine
     * @param exposureCache thread-safe exposure snapshot cache
     * @param clock deterministic application clock
     */
    public ClientBalanceService(
            CondicionCrediticiaRepository condicionRepository,
            CompraRepository compraRepository,
            FinanciamientoRepository financiamientoRepository,
            CuotaRepository cuotaRepository,
            CorteRepository corteRepository,
            ItemCorteRepository itemCorteRepository,
            PagoRepository pagoRepository,
            FinancialEngine financialEngine,
            ClientExposureCache exposureCache,
            Clock clock) {
        this(
                condicionRepository,
                compraRepository,
                financiamientoRepository,
                cuotaRepository,
                corteRepository,
                itemCorteRepository,
                pagoRepository,
                financialEngine,
                new CutoffOverdueCalculator(
                        itemCorteRepository, compraRepository, cuotaRepository, financialEngine, condicionRepository),
                exposureCache,
                clock);
    }

    /**
     * Constructs the client balance computation service with a shared cache and overdue calculator.
     *
     * @param condicionRepository active credit condition repository
     * @param compraRepository credit purchase repository
     * @param financiamientoRepository installment financing repository
     * @param cuotaRepository installment schedule repository
     * @param corteRepository cut-off statement repository
     * @param itemCorteRepository billed statement item repository
     * @param pagoRepository payment receipt repository
     * @param financialEngine pure domain financial engine
     * @param cutoffOverdueCalculator shared overdue compensatory and mora evaluator
     * @param exposureCache thread-safe exposure snapshot cache
     * @param clock deterministic application clock
     */
    @Autowired
    public ClientBalanceService(
            CondicionCrediticiaRepository condicionRepository,
            CompraRepository compraRepository,
            FinanciamientoRepository financiamientoRepository,
            CuotaRepository cuotaRepository,
            CorteRepository corteRepository,
            ItemCorteRepository itemCorteRepository,
            PagoRepository pagoRepository,
            FinancialEngine financialEngine,
            CutoffOverdueCalculator cutoffOverdueCalculator,
            ClientExposureCache exposureCache,
            Clock clock) {
        this.condicionRepository = Objects.requireNonNull(
                condicionRepository, "CondicionCrediticiaRepository must not be null.");
        this.compraRepository = Objects.requireNonNull(compraRepository, "CompraRepository must not be null.");
        this.financiamientoRepository = Objects.requireNonNull(
                financiamientoRepository, "FinanciamientoRepository must not be null.");
        this.cuotaRepository = Objects.requireNonNull(cuotaRepository, "CuotaRepository must not be null.");
        this.corteRepository = Objects.requireNonNull(corteRepository, "CorteRepository must not be null.");
        this.itemCorteRepository = Objects.requireNonNull(
                itemCorteRepository, "ItemCorteRepository must not be null.");
        this.pagoRepository = Objects.requireNonNull(pagoRepository, "PagoRepository must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.cutoffOverdueCalculator = Objects.requireNonNull(
                cutoffOverdueCalculator, "CutoffOverdueCalculator must not be null.");
        this.exposureCache = Objects.requireNonNull(exposureCache, "ClientExposureCache must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Evicts cached exposure snapshots for a customer after state mutations.
     *
     * @param clientId customer UUID
     */
    public void invalidateExposureCache(UUID clientId) {
        exposureCache.evict(clientId);
    }

    /**
     * Returns the credit condition agreed when the purchase was registered.
     *
     * @param compra credit purchase
     * @param fallback condition used for legacy purchases without a pinned version
     * @return agreed condition
     */
    public CondicionCrediticia resolveConditionForPurchase(Compra compra, CondicionCrediticia fallback) {
        return cutoffOverdueCalculator.resolveForPurchase(compra, fallback);
    }

    /**
     * Loads the active credit condition for a customer or throws HTTP 404 if missing.
     *
     * @param clientId customer UUID
     * @return active {@link CondicionCrediticia}
     */
    public CondicionCrediticia requireActiveCondition(UUID clientId) {
        return condicionRepository.findByClienteIdClienteAndVigenteHastaIsNull(clientId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El cliente no cuenta con condiciones crediticias vigentes."));
    }

    /**
     * Computes live debt, available credit, overdue days, health status, and Art. 1257 breakdown.
     *
     * @param cliente customer aggregate
     * @param activeCondition customer's active credit condition
     * @return live exposure snapshot anchored to {@link Clock}
     */
    public ClientExposureSnapshot computeExposure(Cliente cliente, CondicionCrediticia activeCondition) {
        LocalDate today = LocalDate.now(clock);
        boolean readWriteTx = TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        if (!readWriteTx) {
            ClientExposureSnapshot cached = exposureCache.get(
                    cliente.getIdCliente(), activeCondition.getIdCondicion(), today);
            if (cached != null) {
                return cached;
            }
        }

        long cacheGeneration = exposureCache.generation();
        ClientExposureSnapshot snapshot = computeExposureFresh(cliente, activeCondition, today);
        if (!readWriteTx) {
            exposureCache.put(
                    cliente.getIdCliente(), activeCondition.getIdCondicion(), today, snapshot, cacheGeneration);
        }
        return snapshot;
    }

    private ClientExposureSnapshot computeExposureFresh(
            Cliente cliente,
            CondicionCrediticia activeCondition,
            LocalDate today) {
        List<Corte> allCortes = corteRepository.findByClienteIdOrderByFechaHoraCorteDesc(cliente.getIdCliente());
        List<Corte> unpaidCortes = allCortes.stream()
                .filter(c -> c.getEstado() != CutoffStatus.PAGADO)
                .sorted(Comparator.comparing(Corte::getFechaPago)
                        .thenComparing(Corte::getFechaHoraCorte)
                        .thenComparing(c -> c.getSecuencia() != null ? c.getSecuencia() : (short) 1))
                .toList();

        List<Corte> dueOrOverdueCortes = unpaidCortes.stream()
                .filter(c -> !c.getFechaPago().isAfter(today))
                .toList();
        List<Corte> upcomingCortes = unpaidCortes.stream()
                .filter(c -> c.getFechaPago().isAfter(today))
                .toList();

        BigDecimal dueCutoffsWithMora = ZERO_MONEY;
        BigDecimal totalMora = ZERO_MONEY;
        BigDecimal totalOverdueCompensatory = ZERO_MONEY;
        BigDecimal totalCompensatory = ZERO_MONEY;
        BigDecimal totalPrincipalDue = ZERO_MONEY;
        BigDecimal statementBaseTotal = ZERO_MONEY;

        for (Corte corte : dueOrOverdueCortes) {
            CutoffOverdueCalculator.CutoffOverdueEvaluation eval =
                    cutoffOverdueCalculator.evaluate(corte, activeCondition, today);
            totalMora = totalMora.add(eval.moratoryInterest()).setScale(2, RoundingMode.HALF_UP);
            totalOverdueCompensatory = totalOverdueCompensatory.add(eval.overdueCompensatory())
                    .setScale(2, RoundingMode.HALF_UP);
            totalCompensatory = totalCompensatory.add(eval.totalCompensatory())
                    .setScale(2, RoundingMode.HALF_UP);
            totalPrincipalDue = totalPrincipalDue.add(eval.capital())
                    .setScale(2, RoundingMode.HALF_UP);
            statementBaseTotal = statementBaseTotal.add(corte.getTotalCorte())
                    .setScale(2, RoundingMode.HALF_UP);
            dueCutoffsWithMora = dueCutoffsWithMora.add(eval.totalDue())
                    .setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal upcomingCutoffsTotal = upcomingCortes.stream()
                .map(Corte::getTotalCorte)
                .reduce(ZERO_MONEY, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        LocalDate nextUpcomingDueDate = upcomingCortes.isEmpty() ? null : upcomingCortes.get(0).getFechaPago();

        int overdueDays = 0;
        Corte oldestDueOrOverdue = dueOrOverdueCortes.isEmpty() ? null : dueOrOverdueCortes.get(0);
        if (oldestDueOrOverdue != null && today.isAfter(oldestDueOrOverdue.getFechaPago())) {
            overdueDays = CommercialCalendar.daysBetween(oldestDueOrOverdue.getFechaPago(), today);
        }

        ClientHealthStatus healthStatus;
        if (cliente.getEstado() == ClientStatus.BLOQUEADO
                || cliente.getEstado() == ClientStatus.INACTIVO
                || overdueDays > AUTO_BLOCK_OVERDUE_DAYS) {
            healthStatus = ClientHealthStatus.BLOQUEADO;
        } else if (overdueDays > 0) {
            healthStatus = ClientHealthStatus.CON_ATRASO;
        } else {
            healthStatus = ClientHealthStatus.AL_DIA;
        }

        BigDecimal rawUnbilledInstallments = cuotaRepository.sumUnbilledInstallmentsAmount(
                cliente.getIdCliente(),
                List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                PurchaseStatus.REGISTRADA);
        BigDecimal unbilledInstallmentsAmount = rawUnbilledInstallments == null
                ? ZERO_MONEY
                : rawUnbilledInstallments.setScale(2, RoundingMode.HALF_UP);

        List<Compra> unbilledSingles = compraRepository.findUnbilledPurchases(
                cliente.getIdCliente(), PurchaseModality.PAGO_UNICO, PurchaseStatus.REGISTRADA);
        BigDecimal unbilledSinglesWithInterest = ZERO_MONEY;
        TreeMap<LocalDate, UpcomingBucket> upcomingByDate = new TreeMap<>();
        for (Corte corte : upcomingCortes) {
            upcomingByDate.computeIfAbsent(corte.getFechaPago(), d -> new UpcomingBucket())
                    .add(corte.getTotalCorte());
        }
        for (Cuota cuota : cuotaRepository.findUnbilledInstallments(
                cliente.getIdCliente(),
                List.of(InstallmentStatus.PENDIENTE, InstallmentStatus.EXIGIBLE),
                PurchaseStatus.REGISTRADA)) {
            if (cuota.getFechaVencimiento() != null && cuota.getFechaVencimiento().isAfter(today)) {
                upcomingByDate.computeIfAbsent(cuota.getFechaVencimiento(), d -> new UpcomingBucket())
                        .add(cuota.getImporte());
            }
        }
        for (Compra compra : unbilledSingles) {
            CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForPurchase(compra, activeCondition);
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    compra.getFechaHora(),
                    agreed.getDiaCorte(),
                    agreed.getHoraCorte(),
                    agreed.getDiaPago());
            int elapsedDays = CommercialCalendar.daysBetween(
                    compra.getFechaHora().toLocalDate(), cycle.paymentDate());
            BigDecimal interest = financialEngine.calculateSinglePaymentInterest(
                    compra.getTotalCredito(), agreed.toCompensatoryInterestRate(), elapsedDays);
            BigDecimal totalWithInterest = compra.getTotalCredito().add(interest)
                    .setScale(2, RoundingMode.HALF_UP);
            unbilledSinglesWithInterest = unbilledSinglesWithInterest.add(totalWithInterest)
                    .setScale(2, RoundingMode.HALF_UP);
            if (cycle.paymentDate().isAfter(today)) {
                upcomingByDate.computeIfAbsent(cycle.paymentDate(), d -> new UpcomingBucket())
                        .add(totalWithInterest);
            }
        }
        Map.Entry<LocalDate, UpcomingBucket> nextProjected = upcomingByDate.firstEntry();

        BigDecimal totalBilledUnpaidWithMora = dueCutoffsWithMora.add(upcomingCutoffsTotal)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal currentDebt = financialEngine.calculateTotalDebt(
                totalBilledUnpaidWithMora, unbilledInstallmentsAmount, unbilledSinglesWithInterest);
        BigDecimal availableCredit = financialEngine.calculateAvailableCredit(
                activeCondition.getLimiteCredito(), currentDebt);

        Corte latestCutoff = allCortes.isEmpty() ? null : allCortes.get(0);
        Corte latestClosedCutoff = allCortes.stream()
                .filter(c -> !c.getFechaHoraCorte().toLocalDate().isAfter(today))
                .findFirst()
                .orElse(null);

        return new ClientExposureSnapshot(
                healthStatus,
                overdueDays,
                currentDebt,
                availableCredit,
                totalMora,
                totalCompensatory,
                totalPrincipalDue,
                statementBaseTotal,
                dueCutoffsWithMora,
                oldestDueOrOverdue,
                latestCutoff,
                upcomingCutoffsTotal,
                nextUpcomingDueDate,
                latestClosedCutoff,
                totalOverdueCompensatory,
                nextProjected == null ? ZERO_MONEY : nextProjected.getValue().total,
                nextProjected == null ? null : nextProjected.getKey(),
                nextProjected == null ? 0 : nextProjected.getValue().count);
    }

    /** Running total of obligations that fall due on the same future date. */
    private static final class UpcomingBucket {
        private BigDecimal total = ZERO_MONEY;
        private int count;

        void add(BigDecimal amount) {
            total = total.add(amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.HALF_UP);
            count++;
        }
    }

    /**
     * Converts a customer entity, condition, and exposure snapshot into a {@link ClientSummaryResponse}.
     *
     * @param cliente customer entity
     * @param cond active credit condition
     * @param exposure live credit exposure snapshot
     * @param username portal login identifier
     * @return client summary DTO
     */
    public ClientSummaryResponse toClientSummary(
            Cliente cliente,
            CondicionCrediticia cond,
            ClientExposureSnapshot exposure,
            String username) {
        InterestRate compRate = cond.toCompensatoryInterestRate();
        return new ClientSummaryResponse(
                cliente.getIdCliente(),
                cliente.getCodigoCliente(),
                cliente.getTipoDocumento(),
                cliente.getNumeroDocumento(),
                cliente.getNombres(),
                cliente.getApellidos(),
                cliente.getNombreCompleto(),
                cliente.getTelefono(),
                cliente.getDireccion(),
                username,
                cliente.getEstado(),
                exposure.healthStatus(),
                cond.getMoneda(),
                cond.getLimiteCredito(),
                exposure.currentDebt(),
                exposure.availableCredit(),
                exposure.overdueDays(),
                cond.getDiaCorte(),
                cond.getDiaPago(),
                cond.getPlazoMaxMeses(),
                compRate.toAnnualEffectiveRounded10(),
                compRate.toMonthlyEffectiveRounded10(),
                exposure.totalPayableToday());
    }

    /**
     * Converts a {@link CondicionCrediticia} entity into its full API representation.
     *
     * @param condition persisted credit condition entity
     * @return credit condition DTO with 10-decimal TEM and TEA equivalents
     */
    public CreditConditionDto toCreditConditionDto(CondicionCrediticia condition) {
        InterestRate compRate = condition.toCompensatoryInterestRate();
        InterestRate moraRate = condition.toMoratoryInterestRate();
        return new CreditConditionDto(
                condition.getIdCondicion(),
                condition.getMoneda(),
                condition.getLimiteCredito(),
                condition.getPlazoMaxMeses(),
                condition.getDiaCorte(),
                condition.getHoraCorte(),
                condition.getDiaPago(),
                condition.getTipoTasaComp(),
                condition.getPeriodoTasaComp(),
                condition.getTasaComp(),
                condition.getCapitalizacionDiasComp() != null
                        ? condition.getCapitalizacionDiasComp().intValue()
                        : null,
                compRate.toMonthlyEffectiveRounded10(),
                compRate.toAnnualEffectiveRounded10(),
                condition.getTipoTasaMora(),
                condition.getPeriodoTasaMora(),
                condition.getTasaMora(),
                condition.getCapitalizacionDiasMora() != null
                        ? condition.getCapitalizacionDiasMora().intValue()
                        : null,
                moraRate.toAnnualEffectiveRounded10(),
                condition.isAceptaLey27291(),
                condition.getVigenteDesde());
    }

    /**
     * Builds a bounded page of purchase summaries with batched financing and installment loading.
     *
     * @param cliente target customer
     * @param activeCondition customer's active credit condition
     * @param page zero-based page index
     * @param size requested page size (clamped to 1..100)
     * @return paginated purchase summaries and pagination metadata
     */
    public PagedAccountPurchases buildAccountPurchasesPage(
            Cliente cliente,
            CondicionCrediticia activeCondition,
            int page,
            int size) {
        LocalDate today = LocalDate.now(clock);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PURCHASES_PAGE_SIZE, Math.max(1, size));
        Page<Compra> compraPage = compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(
                cliente.getIdCliente(), PageRequest.of(safePage, safeSize));
        List<AccountPurchaseItemResponse> items = mapAccountPurchases(
                compraPage.getContent(), activeCondition, today);
        return new PagedAccountPurchases(
                items, safePage, safeSize, compraPage.getTotalElements(), compraPage.getTotalPages());
    }

    /**
     * Builds the ordered purchase summary list displayed on merchant statements and client portal.
     *
     * @param cliente target customer
     * @param activeCondition customer's active credit condition
     * @return list of enriched purchase summaries ordered newest first
     */
    public List<AccountPurchaseItemResponse> buildAccountPurchases(
            Cliente cliente,
            CondicionCrediticia activeCondition) {
        LocalDate today = LocalDate.now(clock);
        List<Compra> compras = compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(cliente.getIdCliente());
        return mapAccountPurchases(compras, activeCondition, today);
    }

    private List<AccountPurchaseItemResponse> mapAccountPurchases(
            List<Compra> compras,
            CondicionCrediticia activeCondition,
            LocalDate today) {
        if (compras.isEmpty()) {
            return List.of();
        }
        List<UUID> installmentCompraIds = compras.stream()
                .filter(c -> c.getModalidad() == PurchaseModality.CUOTAS)
                .map(Compra::getIdCompra)
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, Financiamiento> finByCompraId = new HashMap<>();
        Map<UUID, List<Cuota>> cuotasByFinId = new HashMap<>();
        if (!installmentCompraIds.isEmpty()) {
            List<Financiamiento> fins = financiamientoRepository.findByCompraIdCompraIn(installmentCompraIds);
            List<UUID> finIds = new ArrayList<>(fins.size());
            for (Financiamiento fin : fins) {
                if (fin.getCompra() != null && fin.getCompra().getIdCompra() != null) {
                    finByCompraId.put(fin.getCompra().getIdCompra(), fin);
                }
                if (fin.getIdFinanciamiento() != null) {
                    finIds.add(fin.getIdFinanciamiento());
                }
            }
            if (!finIds.isEmpty()) {
                List<Cuota> batchCuotas = cuotaRepository
                        .findByFinanciamientoIdFinanciamientoInOrderByNumeroCuotaAsc(finIds);
                for (Cuota cuota : batchCuotas) {
                    UUID finId = cuota.getFinanciamiento() != null
                            ? cuota.getFinanciamiento().getIdFinanciamiento()
                            : null;
                    if (finId != null) {
                        cuotasByFinId.computeIfAbsent(finId, k -> new ArrayList<>()).add(cuota);
                    }
                }
            }
        }

        List<AccountPurchaseItemResponse> result = new ArrayList<>(compras.size());
        for (Compra compra : compras) {
            if (compra.getModalidad() == PurchaseModality.PAGO_UNICO) {
                CondicionCrediticia agreed = cutoffOverdueCalculator.resolveForPurchase(compra, activeCondition);
                CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                        compra.getFechaHora(),
                        agreed.getDiaCorte(),
                        agreed.getHoraCorte(),
                        agreed.getDiaPago());
                LocalDate dueDate = cycle.paymentDate();
                int elapsedDays = CommercialCalendar.daysBetween(compra.getFechaHora().toLocalDate(), dueDate);
                BigDecimal interest = financialEngine.calculateSinglePaymentInterest(
                        compra.getTotalCredito(), agreed.toCompensatoryInterestRate(), elapsedDays);
                BigDecimal totalWithInterest = compra.getTotalCredito().add(interest).setScale(2, RoundingMode.HALF_UP);
                String statusLabel = resolveSinglePaymentLabel(compra.getEstado(), dueDate, today);

                result.add(new AccountPurchaseItemResponse(
                        compra.getIdCompra(),
                        compra.getCodigoTicket(),
                        compra.getFechaHora(),
                        compra.getDescripcionResumen(),
                        compra.getModalidad(),
                        compra.getTotalCredito(),
                        compra.getNumeroCuotas(),
                        null,
                        totalWithInterest,
                        dueDate,
                        null,
                        null,
                        statusLabel,
                        List.of()));
            } else {
                Financiamiento fin = finByCompraId.get(compra.getIdCompra());
                List<Cuota> cuotas = fin == null
                        ? List.of()
                        : cuotasByFinId.getOrDefault(fin.getIdFinanciamiento(), List.of());

                List<InstallmentScheduleItemResponse> schedule = cuotas.stream()
                        .map(c -> new InstallmentScheduleItemResponse(
                                c.getNumeroCuota(),
                                c.getFechaVencimiento(),
                                false,
                                c.getInteres(),
                                c.getCapital(),
                                c.getImporte(),
                                c.getSaldoInsoluto(),
                                c.getEstado()))
                        .toList();

                LocalDate nextDueDate = cuotas.stream()
                        .filter(c -> c.getEstado() != InstallmentStatus.PAGADA)
                        .map(Cuota::getFechaVencimiento)
                        .findFirst()
                        .orElse(null);

                Integer overdueNumber = cuotas.stream()
                        .filter(c -> c.getEstado() != InstallmentStatus.PAGADA)
                        .filter(c -> today.isAfter(c.getFechaVencimiento()))
                        .map(c -> c.getNumeroCuota().intValue())
                        .findFirst()
                        .orElse(null);

                String statusLabel = resolveInstallmentsLabel(compra.getEstado(), cuotas, overdueNumber);

                result.add(new AccountPurchaseItemResponse(
                        compra.getIdCompra(),
                        compra.getCodigoTicket(),
                        compra.getFechaHora(),
                        compra.getDescripcionResumen(),
                        compra.getModalidad(),
                        compra.getTotalCredito(),
                        compra.getNumeroCuotas(),
                        fin != null ? fin.getCuotaConstante() : null,
                        null,
                        null,
                        nextDueDate,
                        overdueNumber,
                        statusLabel,
                        schedule));
            }
        }
        return result;
    }

    /**
     * Lists completed settlement receipts for a customer ordered newest first.
     *
     * @param cliente target customer
     * @param activeCondition customer's active credit condition
     * @return payment history records with Art. 1257 allocation breakdown
     */
    public List<ClientPaymentRecordResponse> buildClientPayments(
            Cliente cliente,
            CondicionCrediticia activeCondition) {
        List<Pago> payments = pagoRepository.findAllByClienteIdOrderByFechaHoraDesc(cliente.getIdCliente());
        return payments.stream()
                .map(p -> new ClientPaymentRecordResponse(
                        p.getIdPago(),
                        p.getCorte() != null ? p.getCorte().getFechaHoraCorte() : null,
                        p.getFechaHora(),
                        activeCondition.getMoneda(),
                        p.getMontoTotal(),
                        p.getInteresMoratorio(),
                        p.getInteresCompensatorio(),
                        p.getCapital(),
                        p.getMedioPago(),
                        p.getNroOperacion(),
                        p.getCodigoComprobante()))
                .toList();
    }

    private String resolveSinglePaymentLabel(PurchaseStatus status, LocalDate dueDate, LocalDate today) {
        if (status == PurchaseStatus.CANCELADA) {
            return "Cancelada";
        }
        if (status == PurchaseStatus.ANULADA) {
            return "Anulada";
        }
        if (today.isAfter(dueDate)) {
            return "Vencida";
        }
        return "Pendiente al corte";
    }

    private String resolveInstallmentsLabel(
            PurchaseStatus status,
            List<Cuota> cuotas,
            Integer overdueNumber) {
        if (status == PurchaseStatus.CANCELADA
                || (!cuotas.isEmpty() && cuotas.stream().allMatch(c -> c.getEstado() == InstallmentStatus.PAGADA))) {
            return "Pagada";
        }
        if (status == PurchaseStatus.ANULADA) {
            return "Anulada";
        }
        if (overdueNumber != null) {
            return "Cuota " + overdueNumber + " vencida";
        }
        return "Al día";
    }

    /**
     * Paginated purchase slice returned for account statements and portal views.
     *
     * @param items purchase items for the requested page
     * @param page zero-based page index
     * @param size page size applied
     * @param totalElements total purchases matching the customer
     * @param totalPages total available pages
     */
    public record PagedAccountPurchases(
            List<AccountPurchaseItemResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    /**
     * Aggregated exposure snapshot computed for a customer on the current application clock date.
     *
     * @param healthStatus visual portfolio health indicator
     * @param overdueDays days overdue on the oldest due/overdue cut-off statement
     * @param currentDebt total active credit exposure
     * @param availableCredit remaining credit availability floored at {@code 0.00}
     * @param lateFeeInterest accrued moratory interest across due/overdue statements
     * @param compensatoryInterest total compensatory interest across due/overdue statements (original + overdue)
     * @param principalDue billed principal across due/overdue statements
     * @param statementBaseTotal aggregate statement base total excluding moratory and overdue compensatory interest
     * @param totalPayableToday aggregate amount due today across due/overdue statements
     * @param oldestUnpaidCutoff oldest due/overdue cut-off statement or {@code null}
     * @param latestCutoff most recent cut-off statement or {@code null}
     * @param upcomingCutoffsTotal sum of unpaid statements with {@code fechaPago > today}
     * @param nextUpcomingDueDate earliest due date among upcoming statements, or {@code null}
     * @param latestClosedCutoff most recent cut-off statement with cycle date {@code <= today}
     * @param overdueCompensatoryInterest additional compensatory interest accrued past due date
     * @param projectedUpcomingTotal amount falling due on the nearest future date, adding issued
     *     statements, unbilled installments and unbilled single payments (informative, not part of debt)
     * @param projectedUpcomingDueDate nearest future due date, or {@code null}
     * @param projectedUpcomingItemCount number of obligations falling due on that date
     */
    public record ClientExposureSnapshot(
            ClientHealthStatus healthStatus,
            int overdueDays,
            BigDecimal currentDebt,
            BigDecimal availableCredit,
            BigDecimal lateFeeInterest,
            BigDecimal compensatoryInterest,
            BigDecimal principalDue,
            BigDecimal statementBaseTotal,
            BigDecimal totalPayableToday,
            Corte oldestUnpaidCutoff,
            Corte latestCutoff,
            BigDecimal upcomingCutoffsTotal,
            LocalDate nextUpcomingDueDate,
            Corte latestClosedCutoff,
            BigDecimal overdueCompensatoryInterest,
            BigDecimal projectedUpcomingTotal,
            LocalDate projectedUpcomingDueDate,
            int projectedUpcomingItemCount) {

        /**
         * Backward-compatible constructor without projected upcoming figures.
         *
         * @param healthStatus visual portfolio health indicator
         * @param overdueDays days overdue on the oldest due/overdue cut-off statement
         * @param currentDebt total active credit exposure
         * @param availableCredit remaining credit availability floored at {@code 0.00}
         * @param lateFeeInterest accrued moratory interest across due/overdue statements
         * @param compensatoryInterest total compensatory interest across due/overdue statements
         * @param principalDue billed principal across due/overdue statements
         * @param statementBaseTotal aggregate statement base total
         * @param totalPayableToday aggregate amount due today
         * @param oldestUnpaidCutoff oldest due/overdue statement or {@code null}
         * @param latestCutoff most recent statement or {@code null}
         * @param upcomingCutoffsTotal sum of upcoming statements
         * @param nextUpcomingDueDate earliest upcoming due date or {@code null}
         * @param latestClosedCutoff latest closed statement or {@code null}
         * @param overdueCompensatoryInterest additional compensatory interest accrued past due date
         */
        public ClientExposureSnapshot(
                ClientHealthStatus healthStatus,
                int overdueDays,
                BigDecimal currentDebt,
                BigDecimal availableCredit,
                BigDecimal lateFeeInterest,
                BigDecimal compensatoryInterest,
                BigDecimal principalDue,
                BigDecimal statementBaseTotal,
                BigDecimal totalPayableToday,
                Corte oldestUnpaidCutoff,
                Corte latestCutoff,
                BigDecimal upcomingCutoffsTotal,
                LocalDate nextUpcomingDueDate,
                Corte latestClosedCutoff,
                BigDecimal overdueCompensatoryInterest) {
            this(
                    healthStatus,
                    overdueDays,
                    currentDebt,
                    availableCredit,
                    lateFeeInterest,
                    compensatoryInterest,
                    principalDue,
                    statementBaseTotal,
                    totalPayableToday,
                    oldestUnpaidCutoff,
                    latestCutoff,
                    upcomingCutoffsTotal,
                    nextUpcomingDueDate,
                    latestClosedCutoff,
                    overdueCompensatoryInterest,
                    upcomingCutoffsTotal,
                    nextUpcomingDueDate,
                    0);
        }

        /**
         * Backward-compatible constructor defaulting overdue compensatory interest to zero.
         *
         * @param healthStatus visual portfolio health indicator
         * @param overdueDays days overdue on the oldest due/overdue cut-off statement
         * @param currentDebt total active credit exposure
         * @param availableCredit remaining credit availability floored at {@code 0.00}
         * @param lateFeeInterest accrued moratory interest across due/overdue statements
         * @param compensatoryInterest billed compensatory interest across due/overdue statements
         * @param principalDue billed principal across due/overdue statements
         * @param statementBaseTotal aggregate statement base total
         * @param totalPayableToday aggregate amount due today
         * @param oldestUnpaidCutoff oldest due/overdue statement or {@code null}
         * @param latestCutoff most recent statement or {@code null}
         * @param upcomingCutoffsTotal sum of upcoming statements
         * @param nextUpcomingDueDate earliest upcoming due date or {@code null}
         * @param latestClosedCutoff latest closed statement or {@code null}
         */
        public ClientExposureSnapshot(
                ClientHealthStatus healthStatus,
                int overdueDays,
                BigDecimal currentDebt,
                BigDecimal availableCredit,
                BigDecimal lateFeeInterest,
                BigDecimal compensatoryInterest,
                BigDecimal principalDue,
                BigDecimal statementBaseTotal,
                BigDecimal totalPayableToday,
                Corte oldestUnpaidCutoff,
                Corte latestCutoff,
                BigDecimal upcomingCutoffsTotal,
                LocalDate nextUpcomingDueDate,
                Corte latestClosedCutoff) {
            this(
                    healthStatus,
                    overdueDays,
                    currentDebt,
                    availableCredit,
                    lateFeeInterest,
                    compensatoryInterest,
                    principalDue,
                    statementBaseTotal,
                    totalPayableToday,
                    oldestUnpaidCutoff,
                    latestCutoff,
                    upcomingCutoffsTotal,
                    nextUpcomingDueDate,
                    latestClosedCutoff,
                    ZERO_MONEY);
        }

        /**
         * Backward-compatible constructor defaulting upcoming cut-off totals to zero.
         *
         * @param healthStatus visual portfolio health indicator
         * @param overdueDays days overdue on oldest due/overdue statement
         * @param currentDebt total active credit exposure
         * @param availableCredit remaining credit availability
         * @param lateFeeInterest accrued moratory interest
         * @param compensatoryInterest billed compensatory interest
         * @param principalDue billed principal
         * @param statementBaseTotal aggregate base total
         * @param totalPayableToday aggregate amount due today
         * @param oldestUnpaidCutoff oldest due/overdue statement
         * @param latestCutoff most recent statement
         */
        public ClientExposureSnapshot(
                ClientHealthStatus healthStatus,
                int overdueDays,
                BigDecimal currentDebt,
                BigDecimal availableCredit,
                BigDecimal lateFeeInterest,
                BigDecimal compensatoryInterest,
                BigDecimal principalDue,
                BigDecimal statementBaseTotal,
                BigDecimal totalPayableToday,
                Corte oldestUnpaidCutoff,
                Corte latestCutoff) {
            this(
                    healthStatus,
                    overdueDays,
                    currentDebt,
                    availableCredit,
                    lateFeeInterest,
                    compensatoryInterest,
                    principalDue,
                    statementBaseTotal,
                    totalPayableToday,
                    oldestUnpaidCutoff,
                    latestCutoff,
                    ZERO_MONEY,
                    null,
                    latestCutoff,
                    ZERO_MONEY);
        }
    }
}
