package com.credi.credit.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.credi.credit.application.SimulationService;
import com.credi.credit.application.dto.InstallmentScheduleItemResponse;
import com.credi.credit.application.dto.InstallmentSimulationRequest;
import com.credi.credit.application.dto.InstallmentSimulationResponse;
import com.credi.shared.domain.exception.BusinessRuleViolationException;
import com.credi.shared.domain.valueobject.CurrencyCode;
import com.credi.shared.interfaces.rest.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * REST controller tests for {@link SimulationController}.
 */
@ExtendWith(MockitoExtension.class)
class SimulationControllerTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SimulationService simulationService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new SimulationController(simulationService))
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setValidator(validator)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    /**
     * Positive-path tests verifying French installment simulation responses.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies POST /api/store/simulations/installments returns complete schedule DTO.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void simulateInstallmentsReturnsSchedule() throws Exception {
            // Arrange
            UUID clientId = UUID.randomUUID();
            InstallmentSimulationRequest req = new InstallmentSimulationRequest(
                    clientId, new BigDecimal("120.00"), 3, "2026-10-20", null, null, null, null);
            InstallmentSimulationResponse resp = new InstallmentSimulationResponse(
                    CurrencyCode.PEN, LocalDate.of(2026, 12, 5), LocalDateTime.of(2026, 10, 25, 23, 59),
                    16, new BigDecimal("0.0142457484"), new BigDecimal("120.91"),
                    new BigDecimal("41.46"), new BigDecimal("124.37"), new BigDecimal("4.37"),
                    "P' = 120.91", List.of(
                            new InstallmentScheduleItemResponse(
                                    0, LocalDate.of(2026, 11, 5), true,
                                    new BigDecimal("0.91"), BigDecimal.ZERO, BigDecimal.ZERO,
                                    new BigDecimal("120.91"), null)));
            when(simulationService.simulateInstallments(any())).thenReturn(resp);

            // Act
            var res = mockMvc.perform(post("/api/store/simulations/installments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(req)));

            // Assert
            res.andExpect(status().isOk())
                    .andExpect(jsonPath("$.graceDays").value(16))
                    .andExpect(jsonPath("$.capitalizedPrincipal").value(120.91))
                    .andExpect(jsonPath("$.totalPayable").value(124.37));
        }
    }

    /**
     * Error-path tests for validation failures and missing simulation rate terms.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies zero amount returns 400 and missing terms returns 422.
         *
         * @throws Exception if MockMvc invocation fails
         */
        @Test
        void rejectsInvalidAmountAndMissingTerms() throws Exception {
            // Arrange
            InstallmentSimulationRequest badAmount = new InstallmentSimulationRequest(
                    null, BigDecimal.ZERO, 3, null, null, null, null, null);
            InstallmentSimulationRequest missingTerms = new InstallmentSimulationRequest(
                    null, new BigDecimal("100.00"), 3, null, null, null, null, null);
            when(simulationService.simulateInstallments(any())).thenThrow(
                    new BusinessRuleViolationException("SIMULATION_TERMS_REQUIRED", "Debe seleccionar tasa."));

            // Act
            var badRes = mockMvc.perform(post("/api/store/simulations/installments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(badAmount)));
            var termsRes = mockMvc.perform(post("/api/store/simulations/installments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(missingTerms)));

            // Assert
            badRes.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            termsRes.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SIMULATION_TERMS_REQUIRED"));
        }
    }

    /**
     * Neutral-path tests verifying null constructor check.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies null SimulationService dependency throws NullPointerException.
         */
        @Test
        void rejectsNullService() {
            // Arrange
            SimulationService nullService = null;

            // Act
            Throwable thrown = catchThrowable(() -> new SimulationController(nullService));

            // Assert
            assertThat(thrown).isInstanceOf(NullPointerException.class);
        }
    }
}
