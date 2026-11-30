package com.credi.store.application;

import com.credi.audit.AuditLogService;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.store.application.dto.ActiveRateCapSummaryResponse;
import com.credi.store.application.dto.CreateRateCapRequest;
import com.credi.store.application.dto.RateCapResponse;
import com.credi.store.domain.model.ParametroTasa;
import com.credi.store.domain.model.RateKind;
import com.credi.store.domain.repository.ParametroTasaRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service managing BCRP Circular 0008-2021-BCRP statutory interest rate ceilings.
 */
@Service
public class RateCapService {

    private final ParametroTasaRepository parametroTasaRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Constructs the rate cap service.
     *
     * @param parametroTasaRepository BCRP rate cap repository
     * @param auditLogService sanitized audit service
     * @param clock deterministic application clock
     */
    public RateCapService(
            ParametroTasaRepository parametroTasaRepository,
            AuditLogService auditLogService,
            Clock clock) {
        this.parametroTasaRepository = Objects.requireNonNull(
                parametroTasaRepository, "ParametroTasaRepository must not be null.");
        this.auditLogService = Objects.requireNonNull(auditLogService, "AuditLogService must not be null.");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null.");
    }

    /**
     * Lists all historical and active BCRP rate cap versions.
     *
     * @return ordered list of rate cap DTOs
     */
    @Transactional(readOnly = true)
    public List<RateCapResponse> listAllRateCaps() {
        return parametroTasaRepository.findAllByOrderByVigenteDesdeDescMonedaAscTipoTasaAsc().stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Returns the active compensatory and moratory BCRP rate ceilings for a currency evaluated against {@link Clock}.
     *
     * @param currency target currency ({@code PEN} or {@code USD})
     * @return active BCRP ceiling summary
     */
    @Transactional(readOnly = true)
    public ActiveRateCapSummaryResponse getActiveRateCapSummary(CurrencyCode currency) {
        LocalDate today = LocalDate.now(clock);
        ParametroTasa comp = findEffectiveCap(currency, RateKind.COMPENSATORIA, today)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay tope BCRP compensatorio configurado para " + currency + "."));
        ParametroTasa mora = findEffectiveCap(currency, RateKind.MORATORIA, today)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay tope BCRP moratorio configurado para " + currency + "."));

        return new ActiveRateCapSummaryResponse(
                currency,
                comp.getValorMaximo(),
                mora.getValorMaximo(),
                comp.getVigenteDesde(),
                comp.getFuente());
    }

    /**
     * Resolves the active maximum annual effective rate (TEA) ceiling for validation in {@code FinancialEngine}.
     *
     * @param currency target currency
     * @param rateKind compensatory or moratory cap category
     * @return active maximum TEA decimal, or {@code null} if none is configured
     */
    @Transactional(readOnly = true)
    public BigDecimal getActiveMaxTea(CurrencyCode currency, RateKind rateKind) {
        LocalDate today = LocalDate.now(clock);
        return findEffectiveCap(currency, rateKind, today)
                .map(ParametroTasa::getValorMaximo)
                .orElse(null);
    }

    /**
     * Publishes a new versioned BCRP rate cap and records an audit trail entry.
     *
     * @param request rate cap payload with effective validity dates
     * @return created rate cap DTO
     * @throws BusinessRuleViolationException if date bounds are invalid or start date duplicates an existing version
     */
    @Transactional
    public RateCapResponse createRateCap(CreateRateCapRequest request) {
        if (request.validTo() != null && request.validTo().isBefore(request.validFrom())) {
            throw new BusinessRuleViolationException(
                    "INVALID_RATE_CAP_RANGE",
                    "La fecha de fin de vigencia no puede ser anterior a la fecha de inicio.");
        }
        if (parametroTasaRepository.findByMonedaAndTipoTasaAndVigenteDesde(
                request.currency(), request.rateKind(), request.validFrom()).isPresent()) {
            throw new BusinessRuleViolationException(
                    "DUPLICATE_RATE_CAP_DATE",
                    "Ya existe un tope para " + request.currency() + " " + request.rateKind()
                            + " con fecha de inicio " + request.validFrom() + ".");
        }

        List<ParametroTasa> existing = parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                request.currency(), request.rateKind());
        for (ParametroTasa prev : existing) {
            if (prev.getVigenteHasta() == null && prev.getVigenteDesde().isBefore(request.validFrom())) {
                prev.setVigenteHasta(request.validFrom().minusDays(1));
                parametroTasaRepository.save(prev);
            }
        }

        ParametroTasa entity = new ParametroTasa(
                request.currency(),
                request.rateKind(),
                request.maxRateDecimal(),
                request.validFrom(),
                request.validTo(),
                request.source().trim());
        ParametroTasa saved = parametroTasaRepository.save(entity);

        auditLogService.logCurrent(
                "CREAR_TOPE_BCRP",
                "PARAMETRO_TASA",
                saved.getIdParametro(),
                Map.of(
                        "moneda", saved.getMoneda().name(),
                        "tipoTasa", saved.getTipoTasa().name(),
                        "valorMaximo", saved.getValorMaximo(),
                        "vigenteDesde", saved.getVigenteDesde().toString()));

        return toDto(saved);
    }

    private Optional<ParametroTasa> findEffectiveCap(CurrencyCode currency, RateKind kind, LocalDate today) {
        List<ParametroTasa> candidates = parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                currency, kind);
        Optional<ParametroTasa> exactMatch = candidates.stream()
                .filter(p -> !p.getVigenteDesde().isAfter(today))
                .filter(p -> p.getVigenteHasta() == null || !p.getVigenteHasta().isBefore(today))
                .findFirst();
        if (exactMatch.isPresent()) {
            return exactMatch;
        }
        return candidates.stream()
                .filter(p -> !p.getVigenteDesde().isAfter(today))
                .findFirst();
    }

    private RateCapResponse toDto(ParametroTasa entity) {
        return new RateCapResponse(
                entity.getIdParametro(),
                entity.getMoneda(),
                entity.getTipoTasa(),
                entity.getValorMaximo(),
                entity.getVigenteDesde(),
                entity.getVigenteHasta(),
                entity.getFuente());
    }
}
