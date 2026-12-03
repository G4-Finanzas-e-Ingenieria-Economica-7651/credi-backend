package com.credi.credit.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.when;

import com.credi.credit.application.dto.InstallmentSimulationRequest;
import com.credi.credit.application.dto.InstallmentSimulationResponse;
import com.credi.credit.application.dto.OverrideRateInputDto;
import com.credi.credit.domain.model.ClientStatus;
import com.credi.credit.domain.model.Cliente;
import com.credi.credit.domain.model.CondicionCrediticia;
import com.credi.credit.domain.model.DocumentType;
import com.credi.credit.domain.repository.ClienteRepository;
import com.credi.credit.domain.service.FinancialEngine;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.exception.ResourceNotFoundException;
import com.credi.shared.domain.exception.UnauthorizedTenantAccessException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.domain.valueobject.RatePeriod;
import com.credi.shared.domain.valueobject.RateType;
import com.credi.shared.infrastructure.security.AuthenticatedPrincipal;
import com.credi.shared.infrastructure.security.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link SimulationService} covering French-method simulation with client terms,
 * explicit rate/cycle overrides, total grace period row 0, and tenant isolation.
 */
@ExtendWith(MockitoExtension.class)
class SimulationServiceTest {

    private static final UUID STORE_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID STORE_B = UUID.fromString("99999999-9999-9999-9999-999999999999");
    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-10-20T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private ClientBalanceService clientBalanceService;

    private FinancialEngine financialEngine;
    private SimulationService service;

    @BeforeEach
    void setUp() {
        financialEngine = new FinancialEngine();
        service = new SimulationService(clienteRepository, clientBalanceService, financialEngine, FIXED_CLOCK);
        TenantContext.setCurrentPrincipal(
                new AuthenticatedPrincipal(USER_ID, "ADMIN_NEGOCIO", STORE_A, null, "admin@storea.pe"));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    /**
     * Happy-path tests for simulating French installment schedules with client terms and overrides.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies Case 1 simulation using an owned client's contracted terms produces grace row 0
         * plus 3 installments closing at 0.00.
         */
        @Test
        void simulateInstallmentsWithOwnedClientProducesGraceRowAndExactSchedule() {
            // Arrange
            UUID clientId = UUID.randomUUID();
            Cliente cliente = new Cliente(
                    STORE_A, USER_ID, "CLI-001", DocumentType.DNI, "72819043",
                    "Maria", "Mendoza", "987654321", null, ClientStatus.ACTIVO,
                    LocalDateTime.now(FIXED_CLOCK));
            ReflectionTestUtils.setField(cliente, "idCliente", clientId);
            CondicionCrediticia cond = new CondicionCrediticia(
                    cliente, CurrencyCode.PEN, new BigDecimal("500.00"), (short) 6, (short) 25,
                    LocalTime.of(23, 59), (short) 5, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.1850000000"), null, RateType.EFECTIVA, RatePeriod.ANUAL,
                    new BigDecimal("0.0350000000"), null, true, LocalDateTime.now(FIXED_CLOCK));
            when(clienteRepository.findById(clientId)).thenReturn(Optional.of(cliente));
            when(clientBalanceService.requireActiveCondition(clientId)).thenReturn(cond);

            InstallmentSimulationRequest request = new InstallmentSimulationRequest(
                    clientId, new BigDecimal("120.00"), 3, "2026-10-20T18:00:00",
                    null, null, null, null);

            // Act
            InstallmentSimulationResponse response = service.simulateInstallments(request);

            // Assert
            assertThat(response.currency()).isEqualTo(CurrencyCode.PEN);
            assertThat(response.graceDays()).isEqualTo(16);
            assertThat(response.capitalizedPrincipal()).isEqualByComparingTo("120.91");
            assertThat(response.constantInstallment()).isEqualByComparingTo("41.46");
            assertThat(response.totalPayable()).isEqualByComparingTo("124.37");
            assertThat(response.totalInterest()).isEqualByComparingTo("4.37");
            assertThat(response.schedule()).hasSize(4);
            assertThat(response.schedule().get(0).period()).isZero();
            assertThat(response.schedule().get(0).isGrace()).isTrue();
            assertThat(response.schedule().get(3).balance()).isEqualByComparingTo("0.00");
            assertThat(response.formulaSummary()).contains("P' = 120.00").contains("120.91");
        }

        /**
         * Verifies simulation with explicit nominal overrideRate and custom cycle days without a clientId.
         */
        @Test
        void simulateInstallmentsWithNominalOverrideAndCycleOverridesSucceeds() {
            // Arrange
            OverrideRateInputDto overrideRate = new OverrideRateInputDto(
                    RateType.NOMINAL, RatePeriod.ANUAL, new BigDecimal("0.1800"), 30);
            InstallmentSimulationRequest request = new InstallmentSimulationRequest(
                    null, new BigDecimal("120.00"), 3, "2026-09-15",
                    overrideRate, 20, LocalTime.of(20, 0), 26);

            // Act
            InstallmentSimulationResponse response = service.simulateInstallments(request);

            // Assert
            assertThat(graceDaysResponse(response)).isEqualTo(11);
            assertThat(response.firstPaymentDate()).isEqualTo(LocalDate.of(2026, 10, 26));
            assertThat(response.tem()).isEqualByComparingTo("0.0150000000");
            assertThat(response.schedule()).hasSize(4);
        }

        /**
         * Verifies applyGracePeriod = false omits grace row 0 and computes 41.15/41.15/41.14 totaling 123.44.
         */
        @Test
        void simulateInstallmentsWithApplyGraceFalseOmitsGraceRowAndClosesAtZero() {
            // Arrange
            OverrideRateInputDto rate = new OverrideRateInputDto(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);
            InstallmentSimulationRequest zeroGraceReq = new InstallmentSimulationRequest(
                    null, new BigDecimal("120.00"), 3, "2026-10-20T10:00:00",
                    rate, 25, LocalTime.of(23, 59), 5, Boolean.FALSE);

            // Act
            InstallmentSimulationResponse response = service.simulateInstallments(zeroGraceReq);

            // Assert
            assertThat(response.graceDays()).isZero();
            assertThat(response.capitalizedPrincipal()).isEqualByComparingTo("120.00");
            assertThat(response.totalPayable()).isEqualByComparingTo("123.44");
            assertThat(response.totalInterest()).isEqualByComparingTo("3.44");
            assertThat(response.formulaSummary()).startsWith("P = 120.00 (sin gracia) · TEM = ");
            assertThat(response.schedule()).hasSize(3);
            assertThat(response.schedule().get(0).period()).isEqualTo(1);
            assertThat(response.schedule().get(0).isGrace()).isFalse();
            assertThat(response.schedule().get(0).payment()).isEqualByComparingTo("41.15");
            assertThat(response.schedule().get(1).payment()).isEqualByComparingTo("41.15");
            assertThat(response.schedule().get(2).payment()).isEqualByComparingTo("41.14");
            assertThat(response.schedule().get(2).balance()).isEqualByComparingTo("0.00");
        }

        private int graceDaysResponse(InstallmentSimulationResponse response) {
            return response.graceDays();
        }
    }

    /**
     * Error-path tests for missing terms, cross-tenant clients, horizon breaches, and invalid dates.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies simulation without clientId and without overrideRate throws SIMULATION_TERMS_REQUIRED.
         */
        @Test
        void simulateInstallmentsWithoutClientOrOverrideRateThrowsBusinessRuleViolation() {
            // Arrange
            InstallmentSimulationRequest request = new InstallmentSimulationRequest(
                    null, new BigDecimal("120.00"), 3, null, null, null, null, null);

            // Act
            Throwable thrown = catchThrowable(() -> service.simulateInstallments(request));

            // Assert
            assertThat(thrown)
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasFieldOrPropertyWithValue("errorCode", "SIMULATION_TERMS_REQUIRED");
        }

        /**
         * Verifies missing client, cross-tenant client, horizon breach, and invalid timestamp are rejected.
         */
        @Test
        void simulateInstallmentsRejectsCrossTenantUnknownClientBadHorizonAndInvalidDate() {
            // Arrange
            UUID unknownId = UUID.randomUUID();
            UUID storeBClientId = UUID.randomUUID();
            Cliente storeBClient = new Cliente(
                    STORE_B, USER_ID, "CLI-001", DocumentType.DNI, "99887766",
                    "Other", "Store", "999", null, ClientStatus.ACTIVO, LocalDateTime.now(FIXED_CLOCK));
            OverrideRateInputDto rate = new OverrideRateInputDto(
                    RateType.EFECTIVA, RatePeriod.ANUAL, new BigDecimal("0.1850"), null);

            when(clienteRepository.findById(unknownId)).thenReturn(Optional.empty());
            when(clienteRepository.findById(storeBClientId)).thenReturn(Optional.of(storeBClient));

            // Act
            Throwable notFoundThrown = catchThrowable(() -> service.simulateInstallments(
                    new InstallmentSimulationRequest(unknownId, BigDecimal.TEN, 2, null, null, null, null, null)));
            Throwable crossTenantThrown = catchThrowable(() -> service.simulateInstallments(
                    new InstallmentSimulationRequest(
                            storeBClientId, BigDecimal.TEN, 2, null, null, null, null, null)));
            Throwable horizonThrown = catchThrowable(() -> service.simulateInstallments(
                    new InstallmentSimulationRequest(null, BigDecimal.TEN, 13, null, rate, null, null, null)));
            Throwable invalidDateThrown = catchThrowable(() -> service.simulateInstallments(
                    new InstallmentSimulationRequest(null, BigDecimal.TEN, 2, "bad-date", rate, null, null, null)));

            // Assert
            assertThat(notFoundThrown).isInstanceOf(ResourceNotFoundException.class);
            assertThat(crossTenantThrown).isInstanceOf(UnauthorizedTenantAccessException.class);
            assertThat(horizonThrown).isInstanceOf(BusinessRuleViolationException.class);
            assertThat(invalidDateThrown).isInstanceOf(IllegalArgumentException.class);
        }
    }

    /**
     * Neutral and boundary tests for zero-rate simulations and ISO OffsetDateTime / null timestamps.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies zero-rate simulation, default clock timestamp, and OffsetDateTime parsing work cleanly.
         */
        @Test
        void simulateInstallmentsZeroRateAndTimestampFallbacksSucceed() {
            // Arrange
            OverrideRateInputDto zeroNominal = new OverrideRateInputDto(
                    RateType.NOMINAL, RatePeriod.ANUAL, BigDecimal.ZERO, null);
            InstallmentSimulationRequest clockReq = new InstallmentSimulationRequest(
                    null, new BigDecimal("100.00"), 3, null, zeroNominal, null, null, null);
            InstallmentSimulationRequest offsetReq = new InstallmentSimulationRequest(
                    null, new BigDecimal("100.00"), 3, "2026-10-20T10:00:00Z",
                    zeroNominal, null, null, null);

            // Act
            InstallmentSimulationResponse clockRes = service.simulateInstallments(clockReq);
            InstallmentSimulationResponse offsetRes = service.simulateInstallments(offsetReq);

            // Assert
            assertThat(clockRes.totalInterest()).isEqualByComparingTo("0.00");
            assertThat(clockRes.totalPayable()).isEqualByComparingTo("100.00");
            assertThat(clockRes.schedule().get(3).balance()).isEqualByComparingTo("0.00");
            assertThat(offsetRes.graceDays()).isEqualTo(16);
        }
    }
}
