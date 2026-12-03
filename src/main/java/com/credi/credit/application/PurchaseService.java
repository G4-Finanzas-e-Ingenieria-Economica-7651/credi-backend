package com.credi.credit.application;

import com.credi.audit.AuditLogService;
import com.credi.billing.application.CutOffService;
import com.credi.credit.application.dto.CreatePurchaseRequest;
import com.credi.credit.application.dto.InstallmentScheduleItemResponse;
import com.credi.credit.application.dto.PurchaseCartItemRequest;
import com.credi.credit.application.dto.PurchaseDetailLineResponse;
import com.credi.credit.application.dto.PurchaseRecordResponse;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.Compra;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.Cuota;
import com.credi.credit.domain.model.DetalleCompra;
import com.credi.credit.domain.model.Financiamiento;
import com.credi.credit.domain.model.InstallmentStatus;
import com.credi.credit.domain.model.PurchaseModality;
import com.credi.credit.domain.model.PurchaseStatus;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.repository.CompraRepository;
import com.credi.credit.domain.repository.CuotaRepository;
import com.credi.credit.domain.repository.DetalleCompraRepository;
import com.credi.credit.domain.repository.FinanciamientoRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.credit.domain.service.InstallmentPlan;
import com.credi.credit.domain.service.InstallmentScheduleRow;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CommercialCalendar;
import com.credi.shared.domain.valueobject.CycleResolution;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import com.credi.store.domain.model.ProductStatus;
import com.credi.store.domain.model.ProductoServicio;
import com.credi.store.domain.repository.ProductoServicioRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service orchestrating point-of-sale credit purchase validation,
 * revolving credit line checks, French installment persistence, and audit logging.
 */
@Service
public class PurchaseService {

    private static final int AUTO_BLOCK_OVERDUE_DAYS = 30;
    private static final long DEFAULT_OFFLINE_SYNC_MAX_HOURS = 72L;
    private static final long ONLINE_DRAFT_WINDOW_MINUTES = 15L;
    private static final int MAX_QUANTITY_SCALE = 3;

    private final ClienteRepository clienteRepository;
    private final CompraRepository compraRepository;
    private final DetalleCompraRepository detalleCompraRepository;
    private final FinanciamientoRepository financiamientoRepository;
    private final CuotaRepository cuotaRepository;
    private final ProductoServicioRepository productoRepository;
    private final ClientBalanceService clientBalanceService;
    private final FinancialEngine financialEngine;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final long offlineSyncMaxHours;
    private CutOffService cutOffService;

    /**
     * Wires the cut-off service used to bill late offline purchases landing in closed cycles.
     *
     * @param cutOffService cut-off generation service
     */
    @Autowired(required = false)
    public void setCutOffService(@Lazy CutOffService cutOffService) {
        this.cutOffService = cutOffService;
    }

    /**
     * Constructs the point-of-sale purchase service with the default 72-hour offline sync window.
     *
     * @param clienteRepository customer repository
     * @param compraRepository purchase repository
     * @param detalleCompraRepository purchase detail repository
     * @param financiamientoRepository financing header repository
     * @param cuotaRepository installment schedule repository
     * @param productoRepository store catalog repository
     * @param clientBalanceService shared balance computation service
     * @param financialEngine pure domain financial calculation engine
     * @param auditLogService sanitized audit trail service
     * @param clock deterministic application clock
     */
    public PurchaseService(
            ClienteRepository clienteRepository,
            CompraRepository compraRepository,
            DetalleCompraRepository detalleCompraRepository,
            FinanciamientoRepository financiamientoRepository,
            CuotaRepository cuotaRepository,
            ProductoServicioRepository productoRepository,
            ClientBalanceService clientBalanceService,
            FinancialEngine financialEngine,
            AuditLogService auditLogService,
            Clock clock) {
        this(
                clienteRepository,
                compraRepository,
                detalleCompraRepository,
                financiamientoRepository,
                cuotaRepository,
                productoRepository,
                clientBalanceService,
                financialEngine,
                auditLogService,
                clock,
                DEFAULT_OFFLINE_SYNC_MAX_HOURS);
    }

    /**
     * Constructs the point-of-sale purchase service with a configurable offline sync window.
     *
     * @param clienteRepository customer repository
     * @param compraRepository purchase repository
     * @param detalleCompraRepository purchase detail repository
     * @param financiamientoRepository financing header repository
     * @param cuotaRepository installment schedule repository
     * @param productoRepository store catalog repository
     * @param clientBalanceService shared balance computation service
     * @param financialEngine pure domain financial calculation engine
     * @param auditLogService sanitized audit trail service
     * @param clock deterministic application clock
     * @param offlineSyncMaxHours maximum age in hours accepted for offline-synced purchases
     */
    @Autowired
    public PurchaseService(
            ClienteRepository clienteRepository,
            CompraRepository compraRepository,
            DetalleCompraRepository detalleCompraRepository,
            FinanciamientoRepository financiamientoRepository,
            CuotaRepository cuotaRepository,
            ProductoServicioRepository productoRepository,
            ClientBalanceService clientBalanceService,
            FinancialEngine financialEngine,
            AuditLogService auditLogService,
            Clock clock,
            @Value("${credi.purchase.offline-sync-max-hours:72}") long offlineSyncMaxHours) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.compraRepository = Objects.requireNonNull(compraRepository, "CompraRepository must not be null.");
        this.detalleCompraRepository = Objects.requireNonNull(
                detalleCompraRepository, "DetalleCompraRepository must not be null.");
        this.financiamientoRepository = Objects.requireNonNull(
                financiamientoRepository, "FinanciamientoRepository must not be null.");
        this.cuotaRepository = Objects.requireNonNull(cuotaRepository, "CuotaRepository must not be null.");
        this.productoRepository = Objects.requireNonNull(
                productoRepository, "ProductoServicioRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
        this.offlineSyncMaxHours = Math.max(1L, offlineSyncMaxHours);
    }

    /**
     * Lists registered credit purchases within the authenticated store, optionally filtered by client.
     *
     * @param clientId optional customer UUID filter
     * @return list of enriched purchase receipts ordered newest first
     */
    @Transactional(readOnly = true)
    public List<PurchaseRecordResponse> listPurchases(UUID clientId) {
        UUID storeId = TenantContext.requireStoreId(null);
        List<Compra> compras;
        if (clientId != null) {
            Cliente cliente = clienteRepository.findById(clientId)
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
            TenantContext.requireStoreOwnership(cliente.getStoreId());
            compras = compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(clientId);
        } else {
            List<Cliente> storeClients = clienteRepository.findByStoreIdOrderByCodigoClienteAsc(storeId);
            List<Compra> all = new ArrayList<>();
            for (Cliente c : storeClients) {
                all.addAll(compraRepository.findByClienteIdClienteOrderByFechaHoraDesc(c.getIdCliente()));
            }
            all.sort(Comparator.comparing(Compra::getFechaHora).reversed());
            compras = all;
        }

        Map<UUID, ProductoServicio> productsById = new HashMap<>();
        productoRepository.findByStoreIdOrderByCodigoAsc(storeId)
                .forEach(p -> productsById.put(p.getIdProducto(), p));

        return compras.stream()
                .map(c -> mapPurchaseRecord(c, productsById, null))
                .toList();
    }

    /**
     * Validates credit standing, catalog item eligibility, and available credit before persisting
     * a new point-of-sale credit purchase and optional French-method installment schedule.
     *
     * @param request validated cart and modality payload
     * @return persisted purchase receipt including updated available credit
     * @throws BusinessRuleViolationException if client is blocked, credit is insufficient, or modality rules fail
     */
    @Transactional
    public PurchaseRecordResponse createPurchase(CreatePurchaseRequest request) {
        AuthenticatedPrincipal principal = TenantContext.getCurrentPrincipal();
        TenantContext.requireStoreId(null);

        Cliente cliente = clienteRepository.findByIdForUpdate(request.clientId())
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
        TenantContext.requireStoreOwnership(cliente.getStoreId());

        CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
        ClientBalanceService.ClientExposureSnapshot exposure = clientBalanceService.computeExposure(cliente, cond);

        if (cliente.getEstado() == ClientStatus.BLOQUEADO || exposure.overdueDays() > AUTO_BLOCK_OVERDUE_DAYS) {
            throw new BusinessRuleViolationException(
                    "CLIENT_BLOCKED",
                    "Compra rechazada: el cliente se encuentra bloqueado"
                            + (exposure.overdueDays() > AUTO_BLOCK_OVERDUE_DAYS
                            ? " por mora superior a 30 días (" + exposure.overdueDays() + " días)."
                            : "."));
        }
        if (cliente.getEstado() == ClientStatus.INACTIVO) {
            throw new BusinessRuleViolationException(
                    "CLIENT_INACTIVE", "Compra rechazada: el cliente se encuentra inactivo.");
        }

        int effectiveInstallments = request.modality() == PurchaseModality.PAGO_UNICO ? 1 : request.installments();
        if (request.modality() == PurchaseModality.CUOTAS
                && (effectiveInstallments < 2 || effectiveInstallments > cond.getPlazoMaxMeses())) {
            throw new BusinessRuleViolationException(
                    "INVALID_INSTALLMENT_COUNT",
                    "El número de cuotas (" + effectiveInstallments
                            + ") debe estar entre 2 y " + cond.getPlazoMaxMeses() + ".");
        }

        LocalDateTime purchaseDateTime = resolveAndValidatePurchaseDateTime(
                request.purchaseDateTime(), Boolean.TRUE.equals(request.offlineSync()));

        List<ResolvedCartLine> lines = new ArrayList<>(request.items().size());
        Map<UUID, ProductoServicio> productsById = new HashMap<>();
        BigDecimal totalCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (PurchaseCartItemRequest item : request.items()) {
            ProductoServicio product = productoRepository.findById(item.productId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Producto no encontrado: " + item.productId()));
            TenantContext.requireStoreOwnership(product.getStoreId());
            if (product.getEstado() == ProductStatus.AGOTADO) {
                throw new BusinessRuleViolationException(
                        "PRODUCT_OUT_OF_STOCK",
                        "El producto esta agotado y no puede venderse a credito.");
            }
            if (product.getEstado() != ProductStatus.ACTIVO) {
                throw new BusinessRuleViolationException(
                        "PRODUCT_INACTIVE",
                        "El producto " + product.getCodigo() + " (" + product.getDescripcion()
                                + ") está dado de baja.");
            }
            if (request.modality() == PurchaseModality.CUOTAS && !product.isPermiteCuotas()) {
                throw new BusinessRuleViolationException(
                        "INSTALLMENTS_NOT_ALLOWED_FOR_PRODUCT",
                        "El producto " + product.getDescripcion()
                                + " solo admite pago único a fin de mes.");
            }
            if (request.modality() == PurchaseModality.PAGO_UNICO && !product.isPermitePagoUnico()) {
                throw new BusinessRuleViolationException(
                        "SINGLE_PAYMENT_NOT_ALLOWED_FOR_PRODUCT",
                        "El producto " + product.getDescripcion() + " no admite pago único.");
            }

            if (item.quantity().stripTrailingZeros().scale() > MAX_QUANTITY_SCALE) {
                throw new BusinessRuleViolationException(
                        "INVALID_QUANTITY_PRECISION",
                        "La cantidad admite como máximo 3 decimales sin redondeo.");
            }
            BigDecimal quantity = item.quantity().setScale(MAX_QUANTITY_SCALE, RoundingMode.UNNECESSARY);
            BigDecimal subtotal = product.getPrecioCredito()
                    .multiply(quantity)
                    .setScale(2, RoundingMode.HALF_UP);
            totalCredit = totalCredit.add(subtotal).setScale(2, RoundingMode.HALF_UP);
            productsById.put(product.getIdProducto(), product);
            lines.add(new ResolvedCartLine(product, quantity, subtotal));
        }

        InstallmentPlan installmentPlan = null;
        BigDecimal totalDebtImpact;
        if (request.modality() == PurchaseModality.CUOTAS) {
            boolean effectiveApplyGrace = request.applyGracePeriod() == null
                    || Boolean.TRUE.equals(request.applyGracePeriod());
            installmentPlan = financialEngine.calculateInstallmentPlan(
                    totalCredit,
                    cond.toCompensatoryInterestRate(),
                    purchaseDateTime,
                    cond.getDiaCorte(),
                    cond.getHoraCorte(),
                    cond.getDiaPago(),
                    effectiveInstallments,
                    effectiveApplyGrace);
            totalDebtImpact = installmentPlan.totalPayable();
        } else {
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    purchaseDateTime,
                    cond.getDiaCorte(),
                    cond.getHoraCorte(),
                    cond.getDiaPago());
            int elapsedDays = CommercialCalendar.daysBetween(
                    purchaseDateTime.toLocalDate(), cycle.paymentDate());
            BigDecimal singleInterest = financialEngine.calculateSinglePaymentInterest(
                    totalCredit, cond.toCompensatoryInterestRate(), elapsedDays);
            totalDebtImpact = totalCredit.add(singleInterest).setScale(2, RoundingMode.HALF_UP);
        }

        if (totalDebtImpact.compareTo(exposure.availableCredit()) > 0) {
            BigDecimal excedente = totalDebtImpact.subtract(exposure.availableCredit())
                    .setScale(2, RoundingMode.HALF_UP);
            throw new BusinessRuleViolationException(
                    "INSUFFICIENT_CREDIT_LINE",
                    "Crédito insuficiente: el total de la compra con intereses (" + totalDebtImpact
                            + ") supera el disponible (" + exposure.availableCredit()
                            + ") por un excedente de " + excedente + ".");
        }

        String ticketCode = nextTicketCode();
        String summaryDescription = buildSummaryDescription(lines);

        Compra compra = new Compra(
                cliente,
                principal.userId(),
                ticketCode,
                summaryDescription,
                purchaseDateTime,
                cond.getMoneda(),
                request.modality(),
                (short) effectiveInstallments,
                totalCredit,
                PurchaseStatus.REGISTRADA);
        compra.setCondicionId(cond.getIdCondicion());
        Compra savedCompra = compraRepository.save(compra);

        for (int i = 0; i < lines.size(); i++) {
            ResolvedCartLine line = lines.get(i);
            DetalleCompra detail = new DetalleCompra(
                    savedCompra,
                    (short) (i + 1),
                    line.product().getIdProducto(),
                    line.quantity(),
                    line.product().getPrecioCredito(),
                    line.subtotal());
            detalleCompraRepository.save(detail);
        }

        if (installmentPlan != null) {
            Financiamiento fin = new Financiamiento(
                    savedCompra,
                    installmentPlan.initialPrincipal(),
                    (short) installmentPlan.graceDays(),
                    installmentPlan.capitalizedPrincipal(),
                    installmentPlan.monthlyEffectiveRate(),
                    installmentPlan.firstInstallmentDueDate(),
                    (short) installmentPlan.installments(),
                    installmentPlan.constantInstallment());
            Financiamiento savedFin = financiamientoRepository.save(fin);

            for (InstallmentScheduleRow row : installmentPlan.schedule()) {
                Cuota cuota = new Cuota(
                        savedFin,
                        (short) row.installmentNumber(),
                        row.dueDate(),
                        row.principal(),
                        row.interest(),
                        row.totalInstallment(),
                        row.remainingBalance(),
                        InstallmentStatus.PENDIENTE);
                cuotaRepository.save(cuota);
            }
        }

        auditLogService.logCurrent(
                "REGISTRAR_COMPRA",
                "COMPRA",
                savedCompra.getIdCompra(),
                Map.of(
                        "ticket", savedCompra.getCodigoTicket(),
                        "cliente", cliente.getCodigoCliente(),
                        "modalidad", savedCompra.getModalidad().name(),
                        "cuotas", savedCompra.getNumeroCuotas(),
                        "total", savedCompra.getTotalCredito()));

        if (Boolean.TRUE.equals(request.offlineSync())
                && savedCompra.getModalidad() == PurchaseModality.PAGO_UNICO
                && cutOffService != null) {
            LocalDateTime cycleCutOff = CommercialCalendar.resolveCycleForPurchase(
                    savedCompra.getFechaHora(), cond.getDiaCorte(), cond.getHoraCorte(), cond.getDiaPago())
                    .cutOffDateTime();
            if (!cycleCutOff.isAfter(LocalDateTime.now(clock))) {
                cutOffService.generateForClient(cliente.getIdCliente(), cycleCutOff.toLocalDate());
            }
        }

        clientBalanceService.invalidateExposureCache(cliente.getIdCliente());
        ClientBalanceService.ClientExposureSnapshot updatedExposure =
                clientBalanceService.computeExposure(cliente, cond);
        return mapPurchaseRecord(savedCompra, productsById, updatedExposure.availableCredit());
    }

    private PurchaseRecordResponse mapPurchaseRecord(
            Compra compra,
            Map<UUID, ProductoServicio> productsById,
            BigDecimal newAvailableCredit) {
        List<DetalleCompra> details = detalleCompraRepository.findByCompraIdCompraOrderByNumeroLineaAsc(
                compra.getIdCompra());
        List<PurchaseDetailLineResponse> detailDtos = details.stream()
                .map(d -> {
                    ProductoServicio product = productsById.get(d.getProductId());
                    String code = product != null ? product.getCodigo() : "";
                    String desc = product != null ? product.getDescripcion() : compra.getDescripcionResumen();
                    return new PurchaseDetailLineResponse(
                            d.getNumeroLinea(),
                            d.getProductId(),
                            code,
                            desc,
                            d.getCantidad(),
                            d.getPrecioUnitarioCredito(),
                            d.getSubtotal());
                })
                .toList();

        LocalDate firstPaymentDate;
        BigDecimal constantInstallment = null;
        Integer graceDays = null;
        List<InstallmentScheduleItemResponse> schedule = List.of();

        if (compra.getModalidad() == PurchaseModality.CUOTAS) {
            Financiamiento fin = financiamientoRepository.findByCompraIdCompra(compra.getIdCompra()).orElse(null);
            if (fin != null) {
                firstPaymentDate = fin.getFechaPrimerPago();
                constantInstallment = fin.getCuotaConstante();
                graceDays = fin.getDiasGracia().intValue();
                schedule = cuotaRepository.findByFinanciamientoIdFinanciamientoOrderByNumeroCuotaAsc(
                                fin.getIdFinanciamiento()).stream()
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
            } else {
                firstPaymentDate = compra.getFechaHora().toLocalDate();
            }
        } else {
            CondicionCrediticia cond = clientBalanceService.resolveConditionForPurchase(
                    compra,
                    clientBalanceService.requireActiveCondition(compra.getCliente().getIdCliente()));
            CycleResolution cycle = CommercialCalendar.resolveCycleForPurchase(
                    compra.getFechaHora(),
                    cond.getDiaCorte(),
                    cond.getHoraCorte(),
                    cond.getDiaPago());
            firstPaymentDate = cycle.paymentDate();
        }

        return new PurchaseRecordResponse(
                compra.getIdCompra(),
                compra.getCodigoTicket(),
                compra.getDescripcionResumen(),
                compra.getFechaHora(),
                compra.getMoneda(),
                compra.getModalidad(),
                compra.getNumeroCuotas(),
                compra.getTotalCredito(),
                compra.getEstado(),
                firstPaymentDate,
                constantInstallment,
                graceDays,
                newAvailableCredit,
                detailDtos,
                schedule);
    }

    private String nextTicketCode() {
        long seq = compraRepository.nextTicketSequence();
        return seq < 10_000L ? String.format("REC-%04d", seq) : "REC-" + seq;
    }

    private String buildSummaryDescription(List<ResolvedCartLine> lines) {
        String joined = lines.stream()
                .map(line -> line.product().getDescripcion())
                .collect(Collectors.joining(", "));
        return joined.length() > 250 ? joined.substring(0, 247) + "..." : joined;
    }

    private LocalDateTime resolveAndValidatePurchaseDateTime(String raw, boolean offlineSync) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (raw == null || raw.isBlank()) {
            return now;
        }
        LocalDateTime candidate = parsePurchaseDateTime(raw, now);
        if (candidate.isAfter(now)) {
            throw new BusinessRuleViolationException(
                    "INVALID_PURCHASE_DATE",
                    "La fecha de compra no puede ser posterior al horario operativo actual.");
        }
        if (offlineSync) {
            LocalDateTime minAllowed = now.minusHours(offlineSyncMaxHours);
            if (candidate.isBefore(minAllowed)) {
                throw new BusinessRuleViolationException(
                        "INVALID_PURCHASE_DATE",
                        "La fecha de compra offline excede la ventana máxima de "
                                + offlineSyncMaxHours + " horas.");
            }
            return candidate;
        }
        LocalDateTime minOnlineDraft = now.minusMinutes(ONLINE_DRAFT_WINDOW_MINUTES);
        if (!candidate.toLocalDate().equals(now.toLocalDate()) || candidate.isBefore(minOnlineDraft)) {
            throw new BusinessRuleViolationException(
                    "INVALID_PURCHASE_DATE",
                    "La fecha de compra en línea debe estar dentro de la ventana operativa actual.");
        }
        return candidate;
    }

    private LocalDateTime parsePurchaseDateTime(String raw, LocalDateTime now) {
        String trimmed = raw.trim();
        try {
            return LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(trimmed)
                        .atZoneSameInstant(clock.getZone())
                        .toLocalDateTime();
            } catch (DateTimeParseException ignored2) {
                try {
                    return LocalDate.parse(trimmed).atTime(now.toLocalTime());
                } catch (DateTimeParseException ex) {
                    throw new IllegalArgumentException("Invalid purchaseDateTime format: " + raw, ex);
                }
            }
        }
    }

    private record ResolvedCartLine(ProductoServicio product, BigDecimal quantity, BigDecimal subtotal) {
    }
}
