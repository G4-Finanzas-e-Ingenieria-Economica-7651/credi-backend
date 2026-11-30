package com.credi.store.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Unit tests for {@link RateCapService} covering BCRP rate ceiling queries and versioning.
 */
@ExtendWith(MockitoExtension.class)
class RateCapServiceTest {

    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-10-15T12:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ParametroTasaRepository parametroTasaRepository;

    @Mock
    private AuditLogService auditLogService;

    private RateCapService rateCapService;

    @BeforeEach
    void setUp() {
        rateCapService = new RateCapService(parametroTasaRepository, auditLogService, FIXED_CLOCK);
    }

    /**
     * Happy-path tests for BCRP rate cap retrieval, listing, and creation.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies that active compensatory and moratory rate caps are returned for a currency.
         */
        @Test
        void getActiveRateCapSummaryReturnsActiveCaps() {
            // Arrange
            ParametroTasa comp = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0450"),
                    LocalDate.of(2026, 5, 1), null, "BCRP Circular");
            ParametroTasa mora = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.MORATORIA, new BigDecimal("0.1567"),
                    LocalDate.of(2026, 5, 1), null, "BCRP Circular");
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA)).thenReturn(List.of(comp));
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.MORATORIA)).thenReturn(List.of(mora));

            // Act
            ActiveRateCapSummaryResponse summary = rateCapService.getActiveRateCapSummary(CurrencyCode.PEN);

            // Assert
            assertThat(summary.currency()).isEqualTo(CurrencyCode.PEN);
            assertThat(summary.compensatoriaMaxTea()).isEqualByComparingTo("1.0450");
            assertThat(summary.moratoriaMaxTea()).isEqualByComparingTo("0.1567");
        }

        /**
         * Verifies that creating a new rate cap closes the previous open-ended cap and logs an audit entry.
         */
        @Test
        void createRateCapClosesPreviousOpenCapAndPersistsNewCap() {
            // Arrange
            LocalDate newStart = LocalDate.of(2026, 11, 1);
            ParametroTasa previous = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0450"),
                    LocalDate.of(2026, 5, 1), null, "BCRP");
            CreateRateCapRequest request = new CreateRateCapRequest(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.1000"),
                    newStart, null, "BCRP Nov 2026");

            when(parametroTasaRepository.findByMonedaAndTipoTasaAndVigenteDesde(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, newStart)).thenReturn(Optional.empty());
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA)).thenReturn(List.of(previous));
            when(parametroTasaRepository.save(any(ParametroTasa.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Act
            RateCapResponse response = rateCapService.createRateCap(request);

            // Assert
            assertThat(previous.getVigenteHasta()).isEqualTo(newStart.minusDays(1));
            assertThat(response.maxRateDecimal()).isEqualByComparingTo("1.1000");
            verify(auditLogService).logCurrent(
                    eq("CREAR_TOPE_BCRP"), eq("PARAMETRO_TASA"), any(), any());
        }

        /**
         * Verifies listAllRateCaps returns all persisted versions mapped to DTOs.
         */
        @Test
        void listAllRateCapsReturnsOrderedDtos() {
            // Arrange
            ParametroTasa cap = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.1413"),
                    LocalDate.of(2026, 5, 1), LocalDate.of(2026, 10, 31), "BCRP");
            when(parametroTasaRepository.findAllByOrderByVigenteDesdeDescMonedaAscTipoTasaAsc())
                    .thenReturn(List.of(cap));

            // Act
            List<RateCapResponse> result = rateCapService.listAllRateCaps();

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).maxRateDecimal()).isEqualByComparingTo("1.1413");
        }
    }

    /**
     * Error-path tests for invalid date ranges, duplicate dates, and missing caps.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies that creating a rate cap with validTo before validFrom throws BusinessRuleViolationException.
         */
        @Test
        void createRateCapRejectsEndDateBeforeStartDate() {
            // Arrange
            CreateRateCapRequest request = new CreateRateCapRequest(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0450"),
                    LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1), "BCRP");

            // Act
            Throwable thrown = catchThrowable(() -> rateCapService.createRateCap(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("fecha de fin");
        }

        /**
         * Verifies that creating a rate cap with a duplicate effective start date is rejected.
         */
        @Test
        void createRateCapRejectsDuplicateStartDate() {
            // Arrange
            LocalDate start = LocalDate.of(2026, 11, 1);
            CreateRateCapRequest request = new CreateRateCapRequest(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0500"), start, null, "BCRP");
            when(parametroTasaRepository.findByMonedaAndTipoTasaAndVigenteDesde(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, start))
                    .thenReturn(Optional.of(new ParametroTasa(
                            CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0450"),
                            start, null, "BCRP")));

            // Act
            Throwable thrown = catchThrowable(() -> rateCapService.createRateCap(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("Ya existe un tope");
        }

        /**
         * Verifies missing compensatory or moratory caps throw ResourceNotFoundException.
         */
        @Test
        void getActiveRateCapSummaryThrowsWhenCapsMissing() {
            // Arrange
            ParametroTasa comp = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0450"),
                    LocalDate.of(2026, 5, 1), null, "BCRP");
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.USD, RateKind.COMPENSATORIA)).thenReturn(List.of());
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA)).thenReturn(List.of(comp));
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.MORATORIA)).thenReturn(List.of());

            // Act
            Throwable missingCompThrown = catchThrowable(
                    () -> rateCapService.getActiveRateCapSummary(CurrencyCode.USD));
            Throwable missingMoraThrown = catchThrowable(
                    () -> rateCapService.getActiveRateCapSummary(CurrencyCode.PEN));

            // Assert
            assertThat(missingCompThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(missingMoraThrown).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /**
     * Boundary and neutral-path tests for rate cap fallback resolution.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies getActiveMaxTea returns null when missing and falls back to latest started cap when expired.
         */
        @Test
        void getActiveMaxTeaHandlesMissingAndExpiredFallback() {
            // Arrange
            ParametroTasa expired = new ParametroTasa(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA, new BigDecimal("1.0200"),
                    LocalDate.of(2026, 1, 1), LocalDate.of(2026, 9, 30), "BCRP Old");
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.USD, RateKind.MORATORIA)).thenReturn(List.of());
            when(parametroTasaRepository.findByMonedaAndTipoTasaOrderByVigenteDesdeDesc(
                    CurrencyCode.PEN, RateKind.COMPENSATORIA)).thenReturn(List.of(expired));

            // Act
            BigDecimal missing = rateCapService.getActiveMaxTea(CurrencyCode.USD, RateKind.MORATORIA);
            BigDecimal fallback = rateCapService.getActiveMaxTea(CurrencyCode.PEN, RateKind.COMPENSATORIA);

            // Assert
            assertThat(missing).isNull();
            assertThat(fallback).isEqualByComparingTo("1.0200");
        }
    }
}
