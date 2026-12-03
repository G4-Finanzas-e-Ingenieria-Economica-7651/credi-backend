package com.credi.credit.application;

import com.credi.credit.application.dto.InstallmentScheduleItemResponse;
import com.credi.credit.application.dto.InstallmentSimulationRequest;
import com.credi.credit.application.dto.InstallmentSimulationResponse;
import com.credi.credit.application.dto.OverrideRateInputDto;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.credit.domain.service.InstallmentPlan;
import com.credi.credit.domain.service.InstallmentScheduleRow;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.InterestRate;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.TenantContext;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service executing French-method installment simulations with total grace capitalization.
 */
@Service
public class SimulationService {

    private static final int DEFAULT_CUTOFF_DAY = 25;
    private static final LocalTime DEFAULT_CUTOFF_TIME = LocalTime.of(23, 59);
    private static final int DEFAULT_PAYMENT_DAY = 5;
    private static final int DEFAULT_MAX_INSTALLMENTS = 12;
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final ClienteRepository clienteRepository;
    private final ClientBalanceService clientBalanceService;
    private final FinancialEngine financialEngine;
    private final Clock clock;

    /**
     * Constructs the installment simulation service.
     *
     * @param clienteRepository customer repository
     * @param clientBalanceService shared helper resolving active credit conditions
     * @param financialEngine pure domain financial calculation engine
     * @param clock deterministic application clock
     */
    public SimulationService(
            ClienteRepository clienteRepository,
            ClientBalanceService clientBalanceService,
            FinancialEngine financialEngine,
            Clock clock) {
        this.clienteRepository = Objects.requireNonNull(clienteRepository, "ClienteRepository must not be null.");
        this.clientBalanceService = Objects.requireNonNull(
                clientBalanceService, "ClientBalanceService must not be null.");
        this.financialEngine = Objects.requireNonNull(financialEngine, "FinancialEngine must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Simulates a French-method installment schedule using either an owned customer's active terms
     * or explicit form rate/cycle overrides.
     *
     * @param request simulation parameters
     * @return calculated installment plan including initial total-grace row and amortization schedule
     * @throws BusinessRuleViolationException if rate/cycle terms are missing or horizon exceeds limits
     */
    @Transactional(readOnly = true)
    public InstallmentSimulationResponse simulateInstallments(InstallmentSimulationRequest request) {
        TenantContext.requireStoreId(null);

        CurrencyCode currency = CurrencyCode.PEN;
        int maxInstallments = DEFAULT_MAX_INSTALLMENTS;
        int cutoffDay = DEFAULT_CUTOFF_DAY;
        LocalTime cutoffTime = DEFAULT_CUTOFF_TIME;
        int paymentDay = DEFAULT_PAYMENT_DAY;
        InterestRate compRate = null;

        if (request.clientId() != null) {
            Cliente cliente = clienteRepository.findById(request.clientId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado."));
            TenantContext.requireStoreOwnership(cliente.getStoreId());
            CondicionCrediticia cond = clientBalanceService.requireActiveCondition(cliente.getIdCliente());
            currency = cond.getMoneda();
            maxInstallments = cond.getPlazoMaxMeses();
            cutoffDay = cond.getDiaCorte();
            cutoffTime = cond.getHoraCorte();
            paymentDay = cond.getDiaPago();
            compRate = cond.toCompensatoryInterestRate();
        }

        if (request.cutoffDay() != null) {
            cutoffDay = request.cutoffDay();
        }
        if (request.cutoffTime() != null) {
            cutoffTime = request.cutoffTime();
        }
        if (request.paymentDay() != null) {
            paymentDay = request.paymentDay();
        }

        if (request.overrideRate() != null) {
            OverrideRateInputDto override = request.overrideRate();
            Integer capDays = override.tipo() == RateType.NOMINAL
                    ? (override.capitalizacionDias() != null ? override.capitalizacionDias() : 1)
                    : null;
            compRate = new InterestRate(override.tipo(), override.periodo(), override.tasa(), capDays);
        }

        if (compRate == null) {
            throw new BusinessRuleViolationException(
                    "SIMULATION_TERMS_REQUIRED",
                    "Debe seleccionar un cliente o ingresar una tasa compensatoria para simular.");
        }

        financialEngine.validateInstallmentHorizon(request.installments(), maxInstallments);
        LocalDateTime purchaseDateTime = parsePurchaseDateTime(request.purchaseDateTime());
        boolean effectiveApplyGrace = request.applyGracePeriod() == null
                || Boolean.TRUE.equals(request.applyGracePeriod());

        InstallmentPlan plan = financialEngine.calculateInstallmentPlan(
                request.amount(),
                compRate,
                purchaseDateTime,
                cutoffDay,
                cutoffTime,
                paymentDay,
                request.installments(),
                effectiveApplyGrace);

        List<InstallmentScheduleItemResponse> schedule = new ArrayList<>(plan.schedule().size() + 1);
        if (effectiveApplyGrace || plan.graceDays() > 0) {
            schedule.add(new InstallmentScheduleItemResponse(
                    0,
                    plan.cyclePaymentDate(),
                    true,
                    plan.graceInterest(),
                    ZERO_MONEY,
                    ZERO_MONEY,
                    plan.capitalizedPrincipal(),
                    null));
        }

        for (InstallmentScheduleRow row : plan.schedule()) {
            schedule.add(new InstallmentScheduleItemResponse(
                    row.installmentNumber(),
                    row.dueDate(),
                    false,
                    row.interest(),
                    row.principal(),
                    row.totalInstallment(),
                    row.remainingBalance(),
                    null));
        }

        BigDecimal tcea = financialEngine.calculateUnroundedCashFlowTcea(
                plan.initialPrincipal(), purchaseDateTime.toLocalDate(), plan.schedule());
        var displayRates = new InstallmentSimulationResponse.DisplayRates(
                percentage(compRate.toAnnualEffective()), percentage(compRate.toMonthlyEffective()), percentage(tcea));
        String principalFormula = effectiveApplyGrace
                ? "P' = " + plan.initialPrincipal() + " * (1 + TED)^" + plan.graceDays()
                        + " = " + plan.capitalizedPrincipal()
                : "P = " + plan.initialPrincipal() + " (sin gracia)";
        String formulaSummary = principalFormula + " · TEM = " + displayRates.tem() + " % · R = "
                + plan.constantInstallment();

        return new InstallmentSimulationResponse(
                currency,
                plan.firstInstallmentDueDate(),
                plan.cutOffDateTime(),
                plan.graceDays(),
                plan.monthlyEffectiveRate(),
                plan.capitalizedPrincipal(),
                plan.constantInstallment(),
                plan.totalPayable(),
                plan.totalInterest(),
                formulaSummary,
                schedule,
                tcea.setScale(10, RoundingMode.HALF_UP),
                displayRates);
    }

    private String percentage(BigDecimal rate) {
        return rate.movePointRight(2).setScale(7, RoundingMode.HALF_UP).toPlainString();
    }

    private LocalDateTime parsePurchaseDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDateTime.now(clock);
        }
        String trimmed = raw.trim();
        try {
            return LocalDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(trimmed).toLocalDateTime();
            } catch (DateTimeParseException ignored2) {
                try {
                    return LocalDate.parse(trimmed).atTime(LocalDateTime.now(clock).toLocalTime());
                } catch (DateTimeParseException ex) {
                    throw new IllegalArgumentException("Invalid purchaseDateTime format: " + raw, ex);
                }
            }
        }
    }
}
